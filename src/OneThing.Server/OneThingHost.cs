using System.Net;
using System.Text.Json;
using System.Text.Json.Serialization;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Hosting;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.FileProviders;
using Microsoft.Extensions.Logging;
using ModelContextProtocol.AspNetCore;
using OneThing.Core;
using OneThing.Core.Vault;

namespace OneThing.Server;

/// <summary>
/// Composes the local One Thing server: REST API, MCP endpoint, web UI, reminder loop, and integrations.
/// Used by the standalone web host and embedded in the Windows sidebar.
/// </summary>
public static class OneThingHost
{
    public static WebApplicationBuilder CreateBuilder(OneThingServerOptions options, string[]? args = null)
    {
        ArgumentNullException.ThrowIfNull(options);

        // The app's own host moves the tasks if Settings asked for it (see PrepareStorage); what got in the way shows in
        // Settings › Connected apps › GitHub.
        Directory.CreateDirectory(options.DataDirectory);
        var settings = new SettingsStore(options);
        if (PrepareStorage(options, settings, TimeProvider.System) is { } storageProblem)
        {
            new Plugins.Connectors.ConnectorFiles(options.DataDirectory, "github").Update(s => s with { LastResult = "Couldn't move your tasks", Problems = [storageProblem] });
        }

        var builder = WebApplication.CreateSlimBuilder(new WebApplicationOptions
        {
            Args = args ?? [],
            ContentRootPath = AppContext.BaseDirectory,
        });

        builder.WebHost.ConfigureKestrel(kestrel =>
        {
            if (options.LocalOnly)
            {
                kestrel.Listen(IPAddress.Loopback, options.Port);
            }
            else
            {
                kestrel.ListenAnyIP(options.Port);
            }
        });

        builder.Logging.AddFilter("Microsoft.AspNetCore", LogLevel.Warning);

        // The settings read above (one that couldn't be read was set aside then): the app logs why once it starts.
        builder.Services.AddSingleton(settings);
        AddServices(builder.Services, options);
        return builder;
    }

    private static readonly Action<ILogger, string, Exception?> LogSettingsProblem =
        LoggerMessage.Define<string>(LogLevel.Warning, new EventId(1, "SettingsSetAside"), "{Problem}");

    public static void AddServices(IServiceCollection services, OneThingServerOptions options)
    {
        ArgumentNullException.ThrowIfNull(options);
        AddVaultServices(services, options);
        services.AddSingleton(ApiToken.LoadOrCreate(options));
        services.AddSingleton(_ => InstanceLock.Acquire(options.DataDirectory));
        services.AddSingleton<LaunchCodes>();
        services.AddSingleton<AppSessions>();
        services.AddSingleton(OwnerKey.LoadOrCreate(options));
        services.AddSingleton<ServerEvents>();
        services.AddSingleton<IReminderNotifier, EventNotifier>();
        Plugins.PluginHost.AddServices(services, options);
        services.AddSingleton<ReminderLoop>();
        services.AddHostedService(sp => sp.GetRequiredService<ReminderLoop>());
        services.AddSingleton<Hooks.HookService>();
        services.AddHostedService(sp => sp.GetRequiredService<Hooks.HookService>());
        services.AddProblemDetails();
        services.ConfigureHttpJsonOptions(json =>
        {
            json.SerializerOptions.Converters.Add(new JsonStringEnumConverter(JsonNamingPolicy.CamelCase));
            json.SerializerOptions.DefaultIgnoreCondition = JsonIgnoreCondition.Never;
        });
        OpenApiSetup.AddServices(services);
        services.AddMcpServer(McpInfo.Configure)
            .WithHttpTransport(o => o.SessionMode = HttpServerSessionMode.Stateful)
            .WithTools<TodoTools>();
    }

    /// <summary>
    /// The task store and what the tools need, shared by the web host, <c>onething mcp</c> and the <c>ot</c> CLI. Several of
    /// them can use the same vault at once (changes run under a per-vault lock).
    /// </summary>
    public static void AddVaultServices(IServiceCollection services, OneThingServerOptions options)
    {
        ArgumentNullException.ThrowIfNull(options);
        Directory.CreateDirectory(options.DataDirectory);
        services.AddSingleton(options);
        services.TryAddSingleton(TimeProvider.System);
        services.TryAddSingleton<SettingsStore>();
        services.TryAddSingleton(sp => OpenVault(options, sp.GetRequiredService<SettingsStore>(), sp.GetRequiredService<TimeProvider>()));
        services.TryAddSingleton<IBoardStore>(sp => sp.GetRequiredService<VaultBoardStore>());
        services.AddSingleton<VaultLinks>();
        services.AddSingleton<HistoryService>();
        services.AddSingleton(new Hooks.HookStore(options.DataDirectory));
    }

    /// <summary>
    /// The folder the tasks are kept in now: the tasks folder (<see cref="OneThingServerOptions.ResolveVaultPath"/>),
    /// or, with the tasks on GitHub, the app's own copy in its data folder (a folder named for one run still wins).
    /// </summary>
    public static string VaultPathOf(OneThingServerOptions options, SettingsStore settings)
    {
        ArgumentNullException.ThrowIfNull(options);
        ArgumentNullException.ThrowIfNull(settings);
        return settings.UsingGitHub && !options.IsVaultOverridden ? GitHubCopyOf(options) : options.ResolveVaultPath(settings.Current.VaultPath);
    }

    /// <summary>Where the app keeps its copy of the tasks when they live on GitHub.</summary>
    public static string GitHubCopyOf(OneThingServerOptions options)
    {
        ArgumentNullException.ThrowIfNull(options);
        return Path.Combine(options.DataDirectory, "github-tasks");
    }

    /// <summary>
    /// Moves the tasks where Settings asks them to live (Settings › Connected apps › GitHub), at the app's start: only the
    /// app's own host does it (never <c>ot</c> or <c>onething mcp</c>, which keep using where they live now), so nothing changed
    /// before the restart is left behind. Each step can be redone: copies go to a new folder that's then moved into place,
    /// and the location in use changes only once it's all there. Something in the way (a file open in another app) never
    /// stops the app: it keeps using where the tasks are and tries again at the next start. Returns what went wrong.
    /// </summary>
    /// <remarks>To GitHub: the tasks folder is copied into the app's own folder (an older copy there is kept, renamed),
    /// and the tasks folder is left as it is. Back: the app's copy goes into the tasks folder; what that folder had, and
    /// the copy, are kept renamed. Nothing is deleted.</remarks>
    public static string? PrepareStorage(OneThingServerOptions options, SettingsStore settings, TimeProvider time)
    {
        ArgumentNullException.ThrowIfNull(options);
        ArgumentNullException.ThrowIfNull(settings);
        ArgumentNullException.ThrowIfNull(time);
        if (options.IsVaultOverridden || settings.TasksOnGitHub == settings.UsingGitHub)
        {
            return null;
        }

        var copy = Path.GetFullPath(GitHubCopyOf(options));
        var folder = Path.GetFullPath(options.ResolveVaultPath(settings.Current.VaultPath));
        if (StorageProblem(options, folder) is { } problem)
        {
            return problem;
        }

        var stamp = time.GetUtcNow().ToString("yyyyMMdd-HHmmss", System.Globalization.CultureInfo.InvariantCulture);
        try
        {
            if (settings.TasksOnGitHub)
            {
                var fresh = $"{copy}.new-{stamp}";
                CopyFolder(folder, fresh);
                if (Directory.Exists(copy))
                {
                    Directory.Move(copy, $"{copy}.old-{stamp}");
                }

                Directory.Move(fresh, copy);
                settings.SetActiveStorage(SettingsStore.GitHubStorage);
            }
            else
            {
                // Done in steps that can be picked up again: the folder put aside (once), the copy moved in, then the switch.
                if (HasFiles(folder))
                {
                    Directory.Move(folder, $"{folder}.before-github-{stamp}");
                }

                var fresh = $"{folder}.new-{stamp}";
                CopyFolder(copy, fresh);
                Directory.Move(fresh, folder);
                settings.SetActiveStorage(null);
                try
                {
                    Directory.Move(copy, $"{copy}.returned-{stamp}");
                }
                catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
                {
                    // Left where it is: a later switch to GitHub makes a fresh copy anyway.
                }
            }

            return null;
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            return $"Couldn't move your tasks yet ({ex.Message}). They're where they were; it's tried again when One Thing starts (close apps that have files in the tasks folder open).";
        }
    }

    /// <summary>Why the tasks can't move between <paramref name="folder"/> and the app's copy, or null.</summary>
    public static string? StorageProblem(OneThingServerOptions options, string folder)
    {
        ArgumentNullException.ThrowIfNull(options);
        static string Full(string path) => Path.TrimEndingDirectorySeparator(Path.GetFullPath(path)) + Path.DirectorySeparatorChar;
        static bool Inside(string a, string b) => Full(a).StartsWith(Full(b), OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal);
        // Copying one into the other would never end, and a tasks folder holding the data folder would copy its secrets.
        var copy = GitHubCopyOf(options);
        return Inside(copy, folder) || Inside(folder, copy) || Inside(options.DataDirectory, folder)
            ? "The tasks folder holds One Thing's own data folder (or is inside its copy): choose a tasks folder elsewhere first."
            : null;
    }

    private static bool HasFiles(string folder) => Directory.Exists(folder) && Directory.EnumerateFileSystemEntries(folder).Any();

    /// <summary>Copies a tasks folder (its version history, in .git, stays behind: it's per computer).</summary>
    internal static void CopyFolder(string from, string to)
    {
        Directory.CreateDirectory(to);
        if (!Directory.Exists(from))
        {
            return;
        }

        foreach (var file in Directory.GetFiles(from, "*", SearchOption.AllDirectories))
        {
            var relative = Path.GetRelativePath(from, file);
            if (relative.Split(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)[0] is ".git")
            {
                continue;
            }

            var target = Path.Combine(to, relative);
            Directory.CreateDirectory(Path.GetDirectoryName(target)!);
            File.Copy(file, target, overwrite: true);
        }
    }

    /// <summary>Opens the vault the app uses (see <see cref="VaultPathOf"/>).</summary>
    public static VaultBoardStore OpenVault(OneThingServerOptions options, SettingsStore settings, TimeProvider time)
    {
        ArgumentNullException.ThrowIfNull(options);
        ArgumentNullException.ThrowIfNull(settings);
        var vault = VaultPathOf(options, settings);
        return VaultBoardStore.Open(new VaultOptions(vault)
        {
            TimeZone = options.TimeZone,
            Time = time ?? TimeProvider.System,

            // An old board.json moves into the app's own folder only, never into a folder named for one command. The Mac
            // app asks for its own (--import-legacy) whichever folder it names: the App Store one always names it.
            LegacyBoardPath = options.IsVaultOverridden && !options.ImportLegacyIntoExisting ? null : Path.Combine(options.DataDirectory, "board.json"),
            ImportLegacyIntoExisting = options.ImportLegacyIntoExisting,
            Watch = options.WatchVault,
            LockDirectory = options.LockDirectoryFor(vault),
        });
    }

    public static WebApplication Build(WebApplicationBuilder builder)
    {
        ArgumentNullException.ThrowIfNull(builder);
        var app = builder.Build();
        Configure(app);
        return app;
    }

    public static void Configure(WebApplication app)
    {
        ArgumentNullException.ThrowIfNull(app);
        var options = app.Services.GetRequiredService<OneThingServerOptions>();
        var token = app.Services.GetRequiredService<ApiToken>();

        // Fail fast if another instance owns the data folder, or the vault can't be opened.
        app.Services.GetRequiredService<InstanceLock>();
        app.Services.GetRequiredService<IBoardStore>();
        if (app.Services.GetRequiredService<SettingsStore>().Problem is { } settingsProblem)
        {
            LogSettingsProblem(app.Logger, settingsProblem, null);
        }

        app.Use((context, next) => Security.Guard(context, next, options, token));

        var files = new ManifestEmbeddedFileProvider(typeof(OneThingHost).Assembly, "wwwroot");
        app.UseDefaultFiles(new DefaultFilesOptions { FileProvider = files });
        app.UseStaticFiles(new StaticFileOptions
        {
            FileProvider = files,
            // After an update a reload gets the new app, not the browser's older copy (it asks first: usually a 304).
            OnPrepareResponse = context => context.Context.Response.Headers.CacheControl = "no-cache",
        });

        ApiEndpoints.Map(app);
        Hooks.HookEndpoints.Map(app);
        PlanEndpoints.Map(app);
        OpenApiSetup.Map(app);
        Plugins.PluginHost.Map(app);
        app.MapMcp("/mcp");
    }

    /// <summary>Connection details (launch link, MCP URL/config) for the running server.</summary>
    public static ConnectionDto GetConnection(IServiceProvider services)
    {
        ArgumentNullException.ThrowIfNull(services);
        return ApiEndpoints.Connection(services.GetRequiredService<ApiToken>(), services.GetRequiredService<OneThingServerOptions>());
    }

    /// <summary>A single-use browser link that signs in and opens <paramref name="returnPath"/> (default: dashboard).</summary>
    public static string CreateLaunchUrl(IServiceProvider services, string returnPath = "/", TimeSpan? lifetime = null)
    {
        ArgumentNullException.ThrowIfNull(services);
        // Made in this process (the sidebar, the tray, the console): the session it opens is the owner's.
        return ApiEndpoints.LaunchUrl(services.GetRequiredService<LaunchCodes>(), services.GetRequiredService<OneThingServerOptions>(), returnPath, lifetime, owner: true);
    }

    /// <summary>Embedded web UI assets, exposed for hosts that want to check they are present.</summary>
    public static IFileProvider WebAssets => new ManifestEmbeddedFileProvider(typeof(OneThingHost).Assembly, "wwwroot");
}


