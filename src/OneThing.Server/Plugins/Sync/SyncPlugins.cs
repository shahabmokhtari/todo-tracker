using System.Diagnostics;
using System.Text.Json.Nodes;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Hosting;
using OneThing.Core.Sync;

namespace OneThing.Server.Plugins.Sync;

public sealed record SyncChoiceRequest(string? Provider);

public sealed record SyncLibraryRequest(string? Library);

public sealed record SyncDeviceRequest(string? Device);

public sealed record SyncResolveRequest(string? Key, string? Choice, string? Place = null);

public sealed record SyncPlaceRequest(string? Provider, string? Mode);

public sealed record SyncToolRequest(string? Key, string? Tool, string? Place = null);

/// <summary>A private GitHub gist (picked by the person; signs in with the GitHub CLI or GH_TOKEN/GITHUB_TOKEN).</summary>
public sealed class GistSyncProvider(OneThingServerOptions options) : ISyncProvider
{
    // Redirects are followed by GistRemote itself, which checks every hop before sending the token on.
    private static readonly HttpClient Http = new(new SocketsHttpHandler { AllowAutoRedirect = false }) { Timeout = TimeSpan.FromSeconds(60) };
    private readonly Lock _lock = new();
    private Task<string?>? _lookup;
    private DateTime _lookedUp;

    public string Id => "gist";

    public string Name => "GitHub gist";

    public int Order => 30;

    public bool Automatic => false;

    /// <summary>Tests point this at a fake GitHub.</summary>
    internal HttpClient Client { get; init; } = Http;

    /// <summary>How a token is found (tests replace it).</summary>
    internal Func<string?> FindToken { get; init; } = DefaultToken;

    private string IdPath(string library) => Path.Combine(options.DataDirectory, "sync", "gists", Convert.ToHexStringLower(System.Security.Cryptography.SHA256.HashData(System.Text.Encoding.UTF8.GetBytes(library)))[..16] + ".json");

    public SyncAvailability Check(string vaultRoot)
    {
        if (!TokenLookup().IsCompleted)
        {
            // Asking gh can take a moment: never on the caller's thread (the sidebar menu asks from the UI thread).
            return new SyncAvailability(false, "Checking your GitHub sign-in…");
        }

        return Token() is null
            ? new SyncAvailability(false, "Sign in to GitHub first: install the GitHub CLI (https://cli.github.com) and run gh auth login (or set GH_TOKEN).")
            : new SyncAvailability(true, "A private gist on your GitHub account");
    }

    public ISyncRemote CreateRemote(string vaultRoot, string library) =>
        new GistRemote(
            Client,
            TokenAsync,
            () => LoadId(library),
            id => SaveId(library, id),
            library,
            account => SaveId(library, LoadId(library) ?? string.Empty, account),
            making => SaveMaking(library, making));

    public bool MayBeAtUnknownSpot(string library) => Load(library, "making") is not null;

    private void SaveMaking(string library, bool making)
    {
        SaveFile(library, making ? new JsonObject { ["id"] = string.Empty, ["making"] = "yes" } : new JsonObject { ["id"] = string.Empty }, Left(library));
    }

    public SyncSpot? Spot(string library) => LoadId(library) is { Length: > 0 } id ? new SyncSpot(library, id, Load(library, "account")) : null;

    public ISyncRemote RemoteAt(string vaultRoot, SyncSpot spot)
    {
        ArgumentNullException.ThrowIfNull(spot);
        return GistRemote.At(Client, TokenAsync, spot.Id ?? throw new InvalidOperationException("One Thing doesn't know which gist it was."), spot.Account, spot.Library);
    }

    private async Task<string> TokenAsync(CancellationToken cancellationToken) =>
        await TokenLookup().WaitAsync(cancellationToken).ConfigureAwait(false) ?? throw new InvalidOperationException("Sign in to GitHub first (gh auth login).");

    /// <summary>Turned on again, the gist is looked up in the account signed in then.</summary>
    public void Leave(string library)
    {
        if (LoadId(library) is { Length: > 0 })
        {
            SaveId(library, string.Empty);
        }
    }

    private void SaveId(string library, string id, string? account = null)
    {
        if (account is not null && Load(library, "account") == account)
        {
            return;
        }

        var left = Left(library);
        if (id.Length > 0 && LoadId(library) is { Length: > 0 } before && before != id)
        {
            // An older gist of the same name is used from now on: this computer's tasks are still in this one.
            left = [.. left, new SyncSpot(library, before, Load(library, "account"))];
        }

        SaveFile(library, account is null ? new JsonObject { ["id"] = id } : new JsonObject { ["id"] = id, ["account"] = account }, left);
    }

    private void SaveFile(string library, JsonObject content, List<SyncSpot> left)
    {
        if (left.Count > 0)
        {
            content["left"] = new JsonArray([.. left.Select(s => (JsonNode)new JsonObject { ["id"] = s.Id, ["account"] = s.Account })]);
        }

        Directory.CreateDirectory(Path.GetDirectoryName(IdPath(library))!);
        File.WriteAllText(IdPath(library), content.ToJsonString());
    }

    public IReadOnlyList<SyncSpot> LeftBehind(string library) => Left(library);

    public void ForgetLeftBehind(string library, IReadOnlyList<SyncSpot> noted)
    {
        if (Saved(library) is { } saved)
        {
            var rest = Left(library).Except(noted).ToList();
            saved.Remove("left");
            SaveFile(library, saved, rest);
        }
    }

    private List<SyncSpot> Left(string library)
    {
        try
        {
            return [.. (Saved(library)?["left"]?.AsArray() ?? []).Select(s => new SyncSpot(library, s?["id"]?.GetValue<string>(), s?["account"]?.GetValue<string>())).Where(s => s.Id is { Length: > 0 })];
        }
        catch (InvalidOperationException)
        {
            return [];
        }
    }

    private JsonObject? Saved(string library)
    {
        try
        {
            return File.Exists(IdPath(library)) ? JsonNode.Parse(File.ReadAllText(IdPath(library))) as JsonObject : null;
        }
        catch (Exception ex) when (ex is System.Text.Json.JsonException or IOException)
        {
            return null;
        }
    }

    private string? LoadId(string library) => Load(library, "id");

    private string? Load(string library, string name)
    {
        try
        {
            return File.Exists(IdPath(library)) ? JsonNode.Parse(File.ReadAllText(IdPath(library)))?[name]?.GetValue<string>() : null;
        }
        catch (Exception ex) when (ex is System.Text.Json.JsonException or IOException or InvalidOperationException)
        {
            return null;
        }
    }

    private string? Token() => TokenLookup() is { IsCompletedSuccessfully: true } done ? done.Result : null;

    /// <summary>The token, looked up in the background and remembered for a few minutes.</summary>
    private Task<string?> TokenLookup()
    {
        lock (_lock)
        {
            var age = DateTime.UtcNow - _lookedUp;
            var stale = _lookup is { IsCompleted: true } done && age > (done.Result is null ? TimeSpan.FromMinutes(1) : TimeSpan.FromMinutes(10));
            if (_lookup is null || stale)
            {
                _lookedUp = DateTime.UtcNow;
                _lookup = Task.Run(FindToken);
            }

            return _lookup;
        }
    }

    // The GitHub CLI wherever it's installed (an app started from the Dock or a launcher has a short PATH).
    private static string? DefaultToken() => GitHub.GitHubCli.Token();
}

/// <summary>
/// What every sync provider plugin adds: the sync service, its background loop, its endpoints and panel (shared by all
/// of them), and its own <see cref="ISyncProvider"/>. Its id is <see cref="IdPrefix"/> and the provider's id.
/// </summary>
public abstract class SyncProviderPlugin : ITodoPlugin
{
    /// <summary>Every sync plugin's id starts with this (the Sync section in Settings lists them by it).</summary>
    public const string IdPrefix = "sync-";

    public abstract PluginInfo Info { get; }

    public string? WebModule => "/js/plugins/sync.js";

    public void ConfigureServices(IServiceCollection services, OneThingServerOptions options)
    {
        ArgumentNullException.ThrowIfNull(services);
        services.TryAddSingleton(CloudEnvironment.Current);
        services.TryAddSingleton<SyncService>();
        services.TryAddEnumerable(ServiceDescriptor.Singleton<IHostedService, SyncLoop>());
        services.AddSingleton(sp =>
        {
            var provider = Provider(sp, options);
            return provider.PluginId == Info.Id ? provider : throw new InvalidOperationException($"The sync place {provider.Id} belongs to the plugin {provider.PluginId}, not {Info.Id}.");
        });
    }

    protected abstract ISyncProvider Provider(IServiceProvider services, OneThingServerOptions options);
}

/// <summary>Sync through OneDrive (on by default).</summary>
public sealed class OneDriveSyncPlugin : SyncProviderPlugin
{
    public override PluginInfo Info { get; } = new("sync-onedrive", "OneDrive sync", "Syncs your tasks with your other computers through OneDrive (a work or school account first, then personal).");

    protected override ISyncProvider Provider(IServiceProvider services, OneThingServerOptions options) =>
        new OneDriveSyncProvider(services.GetRequiredService<CloudEnvironment>());
}

/// <summary>Sync through iCloud Drive (on by default).</summary>
public sealed class ICloudSyncPlugin : SyncProviderPlugin
{
    public override PluginInfo Info { get; } = new("sync-icloud", "iCloud Drive sync", "Syncs your tasks with your Mac, iPhone and iPad through iCloud Drive.");

    protected override ISyncProvider Provider(IServiceProvider services, OneThingServerOptions options) =>
        new ICloudSyncProvider(services.GetRequiredService<CloudEnvironment>());
}

/// <summary>Sync through a private GitHub gist (off by default).</summary>
public sealed class GistSyncPlugin : SyncProviderPlugin
{
    public override PluginInfo Info { get; } = new("sync-gist", "GitHub gist sync", "Syncs your tasks through a private gist on your GitHub account (uses the GitHub CLI's sign-in).", DefaultEnabled: false);

    protected override ISyncProvider Provider(IServiceProvider services, OneThingServerOptions options) => new GistSyncProvider(options);
}

/// <summary>The Sync panel's API (only when a sync plugin is on).</summary>
public static class SyncEndpoints
{
    public static void Map(WebApplication app)
    {
        ArgumentNullException.ThrowIfNull(app);
        if (app.Services.GetService<SyncService>() is null)
        {
            return;
        }

        var group = app.MapGroup("/api/plugins/sync").AddEndpointFilter(ApiEndpoints.MapDomainErrors)
            .OwnerOnlyChanges("Only you can change how your tasks sync: in Settings › Sync of the One Thing app.");
        group.MapGet("/", (SyncService sync) => sync.View);
        group.MapPost("/now", (SyncService sync, CancellationToken cancellationToken) => sync.SyncNowAsync(cancellationToken));
        group.MapPut("/provider", async (SyncChoiceRequest request, SyncService sync, CancellationToken cancellationToken) =>
        {
            await sync.ChooseAsync(request.Provider ?? "auto", cancellationToken).ConfigureAwait(false);
            return sync.View;
        });
        group.MapPut("/library", (SyncLibraryRequest request, SyncService sync) =>
        {
            sync.SetLibrary(request.Library ?? string.Empty);
            return sync.View;
        });
        group.MapPost("/forget", (SyncDeviceRequest request, SyncService sync, CancellationToken cancellationToken) =>
            sync.ForgetAsync(request.Device ?? string.Empty, cancellationToken));
        group.MapPost("/resolve", (SyncResolveRequest request, SyncService sync, CancellationToken cancellationToken) =>
            sync.ResolveAsync(request.Key ?? string.Empty, request.Choice ?? string.Empty, request.Place, cancellationToken));
        group.MapPut("/places", async (SyncPlaceRequest request, SyncService sync, CancellationToken cancellationToken) =>
        {
            await sync.SetModeAsync(request.Provider ?? string.Empty, request.Mode ?? string.Empty, cancellationToken).ConfigureAwait(false);
            return sync.View;
        });
        group.MapPost("/compare", async (SyncToolRequest request, SyncService sync, CancellationToken cancellationToken) =>
        {
            await sync.OpenMergeToolAsync(request.Key ?? string.Empty, request.Tool ?? string.Empty, request.Place, cancellationToken).ConfigureAwait(false);
            return Results.NoContent();
        });
    }
}
