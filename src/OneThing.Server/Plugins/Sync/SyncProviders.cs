using OneThing.Core.Sync;

namespace OneThing.Server.Plugins.Sync;

/// <summary>Whether a provider can be used here, and where it syncs (or why not).</summary>
public sealed record SyncAvailability(bool Available, string Detail);

/// <summary>A cloud drive that was used isn't on this computer now.</summary>
public sealed class SyncPlaceGoneException(string message) : InvalidOperationException(message);

/// <summary>
/// Exactly where this computer's tasks were put, to take them out later whatever is chosen or signed in by then.
/// <paramref name="Id"/> and <paramref name="Account"/>: the gist and whose it is, or the folder in a cloud drive.
/// </summary>
public sealed record SyncSpot(string Library, string? Id = null, string? Account = null);

/// <summary>
/// A place devices meet to sync (OneDrive, iCloud Drive, a GitHub gist, ...). Each is a plugin; the sync feature uses
/// the first available one in <see cref="Order"/> unless the person picked one.
/// <para>
/// Adding a place: an <see cref="ISyncRemote"/> (in Core/Sync: where the snapshots and contents go), an
/// <see cref="ISyncProvider"/> that makes it, and a <see cref="SyncProviderPlugin"/> for it listed in
/// <see cref="PluginHost.BuiltIn"/>. Everything else (the engine, the API, the Sync panel, the sidebar's menu) works from
/// <see cref="SyncService.Providers"/>.
/// </para>
/// </summary>
public interface ISyncProvider
{
    string Id { get; }

    string Name { get; }

    /// <summary>The plugin that adds it (switched off: the place is no longer used, at once).</summary>
    string PluginId => SyncProviderPlugin.IdPrefix + Id;

    /// <summary>Lower comes first when choosing automatically.</summary>
    int Order { get; }

    /// <summary>Whether it's chosen automatically when available (a gist is only used when picked).</summary>
    bool Automatic { get; }

    SyncAvailability Check(string vaultRoot);

    /// <summary>The place for one library (a named set of tasks: separate tasks folders sync separately).</summary>
    ISyncRemote CreateRemote(string vaultRoot, string library);

    /// <summary>Where this computer's tasks are now for a library; null: nowhere this knows of.</summary>
    SyncSpot? Spot(string library) => new(library);

    /// <summary>Spots this place moved away from by itself (to an older gist of the same name), with this computer's tasks still there.</summary>
    IReadOnlyList<SyncSpot> LeftBehind(string library) => [];

    /// <summary>Those are written down elsewhere now.</summary>
    void ForgetLeftBehind(string library, IReadOnlyList<SyncSpot> noted)
    {
    }

    /// <summary>This computer's tasks may be at a spot it doesn't know: it was being made, and the answer never came.</summary>
    bool MayBeAtUnknownSpot(string library) => false;

    /// <summary>That spot, and no other that looks like it.</summary>
    ISyncRemote RemoteAt(string vaultRoot, SyncSpot spot)
    {
        ArgumentNullException.ThrowIfNull(spot);
        return CreateRemote(vaultRoot, spot.Library);
    }

    /// <summary>The person stopped using this place: what it remembered about where that was is forgotten (nothing there changes).</summary>
    void Leave(string library)
    {
    }
}

/// <summary>A cloud drive folder on this computer.</summary>
public sealed record CloudFolder(string Provider, string Account, string Root);

/// <summary>What the cloud drive providers look at (the real computer, or a test's).</summary>
public sealed record CloudEnvironment(Func<string, string?> Variable, string Home, Func<string, bool> DirectoryExists, Func<string, IEnumerable<string>> Directories, bool IsWindows, bool IsMac)
{
    /// <summary>This computer's cloud drives (none when ONETHING_CLOUD=off, as tests set: they must never write to a real OneDrive).</summary>
    public static CloudEnvironment Current { get; } = new(
        Environment.GetEnvironmentVariable,
        Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
        path => Environment.GetEnvironmentVariable("ONETHING_CLOUD") != "off" && Directory.Exists(path),
        path => Environment.GetEnvironmentVariable("ONETHING_CLOUD") != "off" && Directory.Exists(path) ? Directory.EnumerateDirectories(path) : [],
        OperatingSystem.IsWindows(),
        OperatingSystem.IsMacOS());

    /// <summary>OneDrive folders, work or school accounts first, then personal.</summary>
    public IReadOnlyList<CloudFolder> OneDrive()
    {
        var found = new List<CloudFolder>();
        void Add(string account, string? root)
        {
            if (root is { Length: > 0 } && DirectoryExists(root) && !found.Exists(f => SamePath(f.Root, root)))
            {
                found.Add(new CloudFolder("onedrive", account, root));
            }
        }

        if (IsWindows)
        {
            Add("work or school", Variable("OneDriveCommercial"));
            Add("personal", Variable("OneDriveConsumer"));
            Add("personal", Variable("OneDrive"));
        }
        else if (IsMac)
        {
            var dirs = Directories(Path.Combine(Home, "Library", "CloudStorage")).Where(d => Path.GetFileName(d).StartsWith("OneDrive", StringComparison.Ordinal)).Order(StringComparer.Ordinal).ToList();
            foreach (var dir in dirs.Where(d => !Path.GetFileName(d).Equals("OneDrive-Personal", StringComparison.Ordinal)))
            {
                Add("work or school", dir);
            }

            foreach (var dir in dirs.Where(d => Path.GetFileName(d).Equals("OneDrive-Personal", StringComparison.Ordinal)))
            {
                Add("personal", dir);
            }
        }

        return found;
    }

    /// <summary>
    /// The iCloud Drive folder (macOS, or iCloud for Windows). The Mac App Store app names it in <c>ONETHING_ICLOUD</c>:
    /// in its sandbox the home folder is another one.
    /// </summary>
    public CloudFolder? ICloud()
    {
        var root = IsMac && Variable("ONETHING_ICLOUD") is { Length: > 0 } given ? given
            : IsMac ? Path.Combine(Home, "Library", "Mobile Documents", "com~apple~CloudDocs")
            : IsWindows ? Path.Combine(Home, "iCloudDrive")
            : null;
        return root is not null && DirectoryExists(root) ? new CloudFolder("icloud", "iCloud", root) : null;
    }

    public bool SamePath(string a, string b) =>
        string.Equals(Path.TrimEndingDirectorySeparator(Path.GetFullPath(a)), Path.TrimEndingDirectorySeparator(Path.GetFullPath(b)), Comparison);

    public bool IsInside(string path, string root)
    {
        var full = Path.TrimEndingDirectorySeparator(Path.GetFullPath(path)) + Path.DirectorySeparatorChar;
        var parent = Path.TrimEndingDirectorySeparator(Path.GetFullPath(root)) + Path.DirectorySeparatorChar;
        return full.StartsWith(parent, Comparison);
    }

    private StringComparison Comparison => IsWindows || IsMac ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal;
}

/// <summary>A cloud drive: devices meet in <c>Apps/OneThingSync</c> inside it.</summary>
public abstract class CloudDriveProvider(CloudEnvironment environment) : ISyncProvider
{
    public const string Folder = "OneThingSync";

    public abstract string Id { get; }

    public abstract string Name { get; }

    public abstract int Order { get; }

    public bool Automatic => true;

    protected CloudEnvironment Cloud { get; } = environment ?? throw new ArgumentNullException(nameof(environment));

    public SyncAvailability Check(string vaultRoot)
    {
        var folders = Folders();
        if (folders.Count == 0)
        {
            return new SyncAvailability(false, $"{Name} isn't set up on this computer.");
        }

        // A tasks folder that is already in this cloud drive is synced file by file by the drive itself; syncing it
        // here too would copy every change twice.
        if (folders.FirstOrDefault(f => Cloud.IsInside(vaultRoot, f.Root)) is { } holder)
        {
            return new SyncAvailability(false, $"Your tasks folder is already in {Name} ({holder.Root}), which copies it as it is. Move it out of {Name} to sync with merging instead.");
        }

        return new SyncAvailability(true, Path.Combine(folders[0].Root, "Apps", Folder));
    }

    public ISyncRemote CreateRemote(string vaultRoot, string library)
    {
        var available = Check(vaultRoot);
        return available.Available ? new FolderRemote(Path.Combine(available.Detail, library)) : throw new SyncPlaceGoneException(available.Detail);
    }

    /// <summary>The folder used then, which needn't be the one picked now (another account was added, say).</summary>
    public ISyncRemote RemoteAt(string vaultRoot, SyncSpot spot)
    {
        ArgumentNullException.ThrowIfNull(spot);
        if (spot.Id is not { } folder)
        {
            return CreateRemote(vaultRoot, spot.Library);
        }

        return Folders().Any(f => Cloud.IsInside(folder, f.Root)) ? new FolderRemote(folder) : throw new SyncPlaceGoneException($"{folder} isn't on this computer now");
    }

    protected abstract IReadOnlyList<CloudFolder> Folders();
}

/// <summary>OneDrive: a work or school account first, then a personal one.</summary>
public sealed class OneDriveSyncProvider(CloudEnvironment environment) : CloudDriveProvider(environment)
{
    public override string Id => "onedrive";

    public override string Name => "OneDrive";

    public override int Order => 10;

    protected override IReadOnlyList<CloudFolder> Folders() => Cloud.OneDrive();
}

/// <summary>iCloud Drive (on a Mac, or with iCloud for Windows).</summary>
public sealed class ICloudSyncProvider(CloudEnvironment environment) : CloudDriveProvider(environment)
{
    public override string Id => "icloud";

    public override string Name => "iCloud Drive";

    public override int Order => 20;

    protected override IReadOnlyList<CloudFolder> Folders() => Cloud.ICloud() is { } folder ? [folder] : [];
}
