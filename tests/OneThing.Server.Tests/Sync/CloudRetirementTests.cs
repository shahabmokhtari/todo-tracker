using Microsoft.Extensions.Time.Testing;
using OneThing.Core.Vault;
using OneThing.Server.Plugins.Sync;

namespace OneThing.Server.Tests.Sync;

/// <summary>Cloud drives that change while in use: what this computer put in the one used before is taken out of that one.</summary>
public sealed class CloudRetirementTests : IDisposable
{
    private readonly string _root = Directory.CreateTempSubdirectory("onething-cloud-").FullName;
    private readonly Dictionary<string, string> _drives = [];
    private readonly VaultBoardStore _store;
    private readonly SyncService _sync;

    public CloudRetirementTests()
    {
        _store = VaultBoardStore.Open(new VaultOptions(Path.Combine(_root, "OneThing")) { TimeZone = TimeZoneInfo.Utc, LockDirectory = Path.Combine(_root, "locks"), Watch = false, EditSettleTime = TimeSpan.Zero });
        var cloud = new CloudEnvironment(name => _drives.GetValueOrDefault(name), Path.Combine(_root, "home"), Directory.Exists, _ => [], IsWindows: true, IsMac: false);
        _sync = new SyncService(_store, [new OneDriveSyncProvider(cloud), new ICloudSyncProvider(cloud)], new OneThingServerOptions { DataDirectory = Path.Combine(_root, "data") }, new FakeTimeProvider(ServerFixture.T0));
    }

    private static CancellationToken Now => TestContext.Current.CancellationToken;

    public void Dispose()
    {
        _sync.Dispose();
        _store.Dispose();
        Directory.Delete(_root, recursive: true);
    }

    private string Drive(string name) => Directory.CreateDirectory(Path.Combine(_root, name)).FullName;

    private static string[] Devices(string drive) =>
        Directory.Exists(Path.Combine(drive, "Apps")) ? Directory.GetFiles(Path.Combine(drive, "Apps"), "*.json", SearchOption.AllDirectories).Where(f => Path.GetFileName(Path.GetDirectoryName(f)) == "devices").ToArray() : [];

    [Fact]
    public async Task Another_account_added_the_tasks_leave_the_first_ones_drive()
    {
        var personal = _drives["OneDriveConsumer"] = Drive("personal");
        await _sync.SyncNowAsync(Now);
        Assert.Single(Devices(personal));

        // Work comes first from now on; off right away, or after a sync there.
        var work = _drives["OneDriveCommercial"] = Drive("work");
        await _sync.SyncNowAsync(Now);
        Assert.Single(Devices(work));
        Assert.Empty(Devices(personal));
        await _sync.ChooseAsync("off", Now);
        Assert.Null(_sync.View.Problem);
        Assert.Empty(Devices(work));
    }

    [Fact]
    public async Task Turned_off_right_after_another_account_was_added_they_leave_the_one_that_was_used()
    {
        var personal = _drives["OneDriveConsumer"] = Drive("personal");
        await _sync.SyncNowAsync(Now);
        _drives["OneDriveCommercial"] = Drive("work");
        await _sync.ChooseAsync("off", Now);
        Assert.Null(_sync.View.Problem);
        Assert.Empty(Devices(personal));
    }

    [Fact]
    public async Task Off_also_covers_the_drive_the_automatic_choice_moved_away_from()
    {
        var icloud = Drive(Path.Combine("home", "iCloudDrive"));
        await _sync.SyncNowAsync(Now);
        Assert.Single(Devices(icloud));
        var onedrive = _drives["OneDriveConsumer"] = Drive("personal");
        await _sync.SyncNowAsync(Now);
        Assert.Single(Devices(onedrive));

        await _sync.ChooseAsync("off", Now);
        Assert.Null(_sync.View.Problem);
        Assert.Empty(Devices(icloud));
        Assert.Empty(Devices(onedrive));
    }

    [Fact]
    public async Task A_drive_thats_gone_is_said_once_and_cleaned_up_if_it_comes_back()
    {
        var personal = _drives["OneDriveConsumer"] = Drive("personal");
        await _sync.SyncNowAsync(Now);
        _drives.Clear();
        await _sync.ChooseAsync("off", Now);
        Assert.Contains("OneDrive", _sync.View.Problem, StringComparison.Ordinal);
        Assert.Null((await _sync.SyncNowAsync(Now)).Problem);
        Assert.Single(Devices(personal));

        _drives["OneDriveConsumer"] = personal;
        Assert.Null((await _sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices(personal));
    }
}
