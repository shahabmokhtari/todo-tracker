using Microsoft.Extensions.Time.Testing;
using OneThing.Core.Sync;
using OneThing.Core.Tests.Sync;
using OneThing.Core.Vault;
using OneThing.Server.Plugins.Sync;

namespace OneThing.Server.Tests.Sync;

/// <summary>
/// Turning gist sync off takes this computer's tasks out of the gist it used, and out of no other: here that one (A) can't
/// be reached at first, and there is another private gist of the same name (B). Made-up tasks, GitHub in memory.
/// </summary>
public sealed class GistRetirementTests : IDisposable
{
    private readonly string _root = Directory.CreateTempSubdirectory("onething-retire-").FullName;
    private readonly FakeGitHub _github = new();
    private readonly List<(VaultBoardStore Store, SyncService Sync)> _started = [];
    private string? _token = "token";
    private ManualResetEventSlim? _lookup;

    private static CancellationToken Now => TestContext.Current.CancellationToken;

    public void Dispose()
    {
        Stop();
        _github.Dispose();
        Directory.Delete(_root, recursive: true);
    }

    private void Stop()
    {
        foreach (var (store, sync) in _started)
        {
            sync.Dispose();
            store.Dispose();
        }

        _started.Clear();
    }

    /// <summary>The app starts (again): only what's on disk is remembered.</summary>
    private async Task<SyncService> Start(bool signedInYet = true)
    {
        Stop();
        var store = VaultBoardStore.Open(new VaultOptions(Path.Combine(_root, "OneThing")) { TimeZone = TimeZoneInfo.Utc, LockDirectory = Path.Combine(_root, "locks"), Watch = false, EditSettleTime = TimeSpan.Zero });
        var options = new OneThingServerOptions { DataDirectory = Path.Combine(_root, "data") };
        var gist = new GistSyncProvider(options) { Client = new HttpClient(_github, disposeHandler: false), FindToken = Token };
        for (var i = 0; signedInYet && i < 200 && gist.Check(store.RootPath).Detail.Contains("Checking", StringComparison.Ordinal); i++)
        {
            await Task.Delay(10, Now);
        }

        var sync = new SyncService(store, [gist], options, new FakeTimeProvider(ServerFixture.T0));
        _started.Add((store, sync));
        return sync;
    }

    /// <summary>Asking the GitHub CLI takes as long as a test wants.</summary>
    private string? Token()
    {
        _lookup?.Wait(TimeSpan.FromSeconds(30));
        return _token;
    }

    private string[] Devices(string id) => [.. _github.Files(id).Keys.Where(f => f.StartsWith("device-", StringComparison.Ordinal))];

    /// <summary>Synced through A (g1); B (g2) is a private copy of it, with the same files.</summary>
    private async Task<SyncService> SyncedThroughA(bool otherIsOlder = false)
    {
        var sync = await Start();
        await sync.ChooseAsync("gist", Now);
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Equal(["g1"], _github.Ids);
        Assert.Single(Devices("g1"));
        _github.Copy("g1", otherIsOlder);
        _github.Asked.Clear();
        return sync;
    }

    private void AssertBUntouched()
    {
        Assert.Single(Devices("g2"));
        Assert.DoesNotContain(_github.Asked, a => a.EndsWith(" g2", StringComparison.Ordinal));
    }

    [Theory]
    [InlineData("public", true)]
    [InlineData("public", false)]
    [InlineData("unsure", true)]
    [InlineData("unsure", false)]
    [InlineData("offline", true)]
    [InlineData("offline", false)]
    [InlineData("signed out", true)]
    [InlineData("signed out", false)]
    [InlineData("another account", true)]
    [InlineData("another account", false)]
    public async Task A_gist_that_cant_be_reached_waits_and_no_other_stands_in_for_it(string why, bool otherIsOlder)
    {
        var sync = await SyncedThroughA(otherIsOlder);
        Break(why, broken: true);

        await sync.ChooseAsync("off", Now);
        Assert.Contains("Couldn't take this computer's tasks out", sync.View.Problem, StringComparison.Ordinal);
        await sync.SyncNowAsync(Now);
        sync = await Start();
        Assert.Contains("Couldn't take this computer's tasks out", (await sync.SyncNowAsync(Now)).Problem, StringComparison.Ordinal);
        Assert.Single(Devices("g1"));
        AssertBUntouched();

        Break(why, broken: false);
        sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
        _github.Asked.Clear();
        await sync.SyncNowAsync(Now);
        Assert.Empty(_github.Asked);
    }

    private void Break(string why, bool broken)
    {
        switch (why)
        {
            case "public": _github.SetPublic("g1", broken); break;
            case "unsure": _github.SetPublic("g1", broken ? null : false); break;
            case "offline": _github.Offline = broken; break;
            case "signed out": _github.Token = broken ? "newer" : "token"; break;
            default: _github.Account = broken ? 2 : 1; break;
        }
    }

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task Turning_sync_off_takes_the_tasks_out_of_the_gist_in_use(bool otherIsOlder)
    {
        var sync = await SyncedThroughA(otherIsOlder);
        await sync.ChooseAsync("off", Now);
        Assert.Null(sync.View.Problem);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
    }

    [Fact]
    public async Task A_gist_the_person_deleted_has_nothing_left_to_take_out()
    {
        var sync = await SyncedThroughA();
        _github.Remove("g1");

        await sync.ChooseAsync("off", Now);
        Assert.Null(sync.View.Problem);
        sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        AssertBUntouched();
    }

    [Fact]
    public async Task It_waits_under_the_name_it_was_used_with_when_the_tasks_get_another_name()
    {
        var sync = await SyncedThroughA();
        Break("offline", broken: true);
        await sync.ChooseAsync("off", Now);
        sync.SetLibrary("Another");
        Break("offline", broken: false);

        sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
    }

    [Fact]
    public async Task Sync_turned_on_again_with_another_gist_still_leaves_the_first_one()
    {
        var sync = await SyncedThroughA();
        Break("another account", broken: true);
        await sync.ChooseAsync("off", Now);
        // Signed in to the other account, sync starts over there with a gist of its own.
        await sync.ChooseAsync("gist", Now);
        await sync.SyncNowAsync(Now);
        Assert.Single(Devices("g3"));
        Assert.Single(Devices("g1"));

        Break("another account", broken: false);
        await sync.ChooseAsync("off", Now);
        sync = await Start();
        await sync.SyncNowAsync(Now);
        Assert.Empty(Devices("g1"));
        Assert.Single(Devices("g3"));
        AssertBUntouched();
        // The other account's is taken out when that one is signed in again.
        Break("another account", broken: true);
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g3"));
    }

    [Fact]
    public async Task Turned_on_again_with_the_same_gist_there_is_nothing_to_take_out()
    {
        var sync = await SyncedThroughA();
        _github.Remove("g2");
        Break("offline", broken: true);
        await sync.ChooseAsync("off", Now);
        Break("offline", broken: false);
        await sync.ChooseAsync("gist", Now);
        await sync.SyncNowAsync(Now);
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Single(Devices("g1"));
    }

    [Fact]
    public async Task What_an_older_version_left_waiting_without_a_gist_is_never_guessed()
    {
        var sync = await SyncedThroughA();
        await sync.ChooseAsync("off", Now);
        _github.Asked.Clear();
        var settings = Assert.Single(Directory.GetFiles(Path.Combine(_root, "data", "sync"), "settings.json", SearchOption.AllDirectories));
        await File.WriteAllTextAsync(settings, """{"provider":"off","modes":"","retire":"gist"}""", Now);

        sync = await Start();
        Assert.Contains("which gist", (await sync.SyncNowAsync(Now)).Problem, StringComparison.Ordinal);
        Assert.Empty(_github.Asked);
        AssertBUntouched();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
    }

    [Fact]
    public async Task Turned_off_while_the_sign_in_is_still_looked_up_it_is_taken_out()
    {
        await SyncedThroughA();
        using var lookup = _lookup = new ManualResetEventSlim();
        var sync = await Start(signedInYet: false);
        var off = sync.ChooseAsync("off", Now);
        lookup.Set();
        await off;
        Assert.Null(sync.View.Problem);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
    }

    [Fact]
    public async Task Turned_off_while_signed_out_here_it_waits_for_the_sign_in()
    {
        await SyncedThroughA();
        _token = null;
        var sync = await Start();
        await sync.ChooseAsync("off", Now);
        Assert.Contains("Couldn't take this computer's tasks out", sync.View.Problem, StringComparison.Ordinal);
        Assert.Single(Devices("g1"));

        _token = "token";
        sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
    }

    [Fact]
    public async Task Choosing_the_gist_again_while_signed_out_keeps_which_one_it_is()
    {
        await SyncedThroughA(otherIsOlder: true);
        _token = null;
        var sync = await Start();
        await sync.ChooseAsync("gist", Now);
        _token = "token";
        sync = await Start();
        await sync.ChooseAsync("off", Now);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
    }

    [Fact]
    public async Task Turned_off_while_the_gist_is_being_made_it_is_taken_out_of_that_one()
    {
        var asked = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        var made = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        _github.BeforeCreate = () =>
        {
            asked.TrySetResult();
            return made.Task;
        };
        var sync = await Start();
        await sync.ChooseAsync("gist", Now);
        var running = Task.Run(() => sync.SyncNowAsync(Now), Now);
        await asked.Task.WaitAsync(TimeSpan.FromSeconds(30), Now);
        var off = sync.ChooseAsync("off", Now);
        Assert.False(off.IsCompleted);
        made.SetResult();
        await running;
        await off;
        Assert.Empty(Devices(Assert.Single(_github.Ids)));

        sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g1"));
    }

    [Fact]
    public async Task A_gist_whose_making_was_never_answered_is_said_and_not_guessed()
    {
        var sync = await Start();
        await sync.ChooseAsync("gist", Now);
        _github.LoseCreated = true;
        Assert.NotNull((await sync.SyncNowAsync(Now)).Problem);
        await sync.ChooseAsync("off", Now);
        Assert.Contains("never said whether it made the gist", sync.View.Problem, StringComparison.Ordinal);
        Assert.Single(Devices("g1"));
        Assert.Empty(_github.Asked);

        // Not forgotten, also after a restart, until it's found the way it says.
        sync = await Start();
        Assert.Contains("never said whether it made the gist", (await sync.SyncNowAsync(Now)).Problem, StringComparison.Ordinal);
        Assert.Single(Devices("g1"));
        await sync.ChooseAsync("gist", Now);
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        await sync.ChooseAsync("off", Now);
        Assert.Null(sync.View.Problem);
        Assert.Empty(Devices("g1"));
        Assert.Equal(["g1"], _github.Ids);
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
    }

    [Fact]
    public async Task Moving_to_an_older_gist_of_the_same_name_takes_the_tasks_out_of_the_first()
    {
        await SyncedThroughA(otherIsOlder: true);
        var sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        await sync.ChooseAsync("off", Now);
        Assert.Null(sync.View.Problem);
        Assert.Empty(Devices("g1"));
        Assert.Empty(Devices("g2"));
    }

    [Fact]
    public async Task Turned_off_while_a_sync_moves_to_an_older_gist_both_are_cleaned()
    {
        await SyncedThroughA(otherIsOlder: true);
        var sync = await Start();
        var asked = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        var go = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        _github.BeforeList = () =>
        {
            asked.TrySetResult();
            return go.Task;
        };
        var running = Task.Run(() => sync.SyncNowAsync(Now), Now);
        await asked.Task.WaitAsync(TimeSpan.FromSeconds(30), Now);
        var off = sync.ChooseAsync("off", Now);
        go.SetResult();
        await running;
        await off;
        Assert.Null(sync.View.Problem);
        Assert.Empty(Devices("g1"));
        Assert.Empty(Devices("g2"));
    }

    [Fact]
    public async Task A_gist_an_older_version_remembered_and_the_person_deleted_doesnt_wait_forever()
    {
        await SyncedThroughA();
        var remembered = Assert.Single(Directory.GetFiles(Path.Combine(_root, "data", "sync", "gists")));
        await File.WriteAllTextAsync(remembered, """{"id":"g1"}""", Now);
        _github.Remove("g1");
        var sync = await Start();
        await sync.ChooseAsync("off", Now);
        Assert.Null(sync.View.Problem);
        AssertBUntouched();
    }

    [Fact]
    public async Task A_gist_that_was_never_asked_for_leaves_nothing_to_say()
    {
        var sync = await Start();
        _github.Offline = true;
        await sync.ChooseAsync("gist", Now);
        Assert.NotNull((await sync.SyncNowAsync(Now)).Problem);
        await sync.ChooseAsync("off", Now);
        Assert.Null(sync.View.Problem);
    }

    private string IdentityFile => Assert.Single(Directory.GetFiles(Path.Combine(_root, "data", "sync"), "device.json", SearchOption.AllDirectories));

    [Theory]
    [InlineData("")]
    [InlineData("damaged")]
    public async Task With_its_identity_unreadable_nothing_is_said_to_be_taken_out(string text)
    {
        await SyncedThroughA();
        var good = await File.ReadAllTextAsync(IdentityFile, Now);
        await File.WriteAllTextAsync(IdentityFile, text, Now);
        var sync = await Start();
        await sync.ChooseAsync("off", Now);
        Assert.Contains("sync identity", sync.View.Problem, StringComparison.Ordinal);
        Assert.Single(Devices("g1"));

        await File.WriteAllTextAsync(IdentityFile, good, Now);
        sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
    }

    [Fact]
    public async Task A_new_identity_still_takes_out_what_the_old_one_put_there()
    {
        var sync = await SyncedThroughA();
        _github.Offline = true;
        await sync.ChooseAsync("off", Now);
        _github.Offline = false;
        File.Delete(IdentityFile);

        sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
    }

    [Fact]
    public async Task Another_library_name_takes_the_tasks_out_from_under_the_old_one()
    {
        var sync = await SyncedThroughA();
        sync.SetLibrary("Another");
        // Off again before any sync under the new name.
        await sync.ChooseAsync("off", Now);
        sync = await Start();
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g1"));
        AssertBUntouched();
    }

    [Fact]
    public async Task Syncing_on_under_another_name_leaves_nothing_under_the_old_one()
    {
        var sync = await SyncedThroughA();
        sync.SetLibrary("Another");
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        Assert.Empty(Devices("g1"));
        Assert.Single(Devices("g3"));
        AssertBUntouched();
    }

    [Fact]
    public async Task Not_found_in_another_account_doesnt_count_as_deleted()
    {
        var sync = await SyncedThroughA();
        _github.Remove("g1");
        Break("another account", broken: true);
        await sync.ChooseAsync("off", Now);
        Assert.Contains("another GitHub account", sync.View.Problem, StringComparison.Ordinal);

        Break("another account", broken: false);
        Assert.Null((await sync.SyncNowAsync(Now)).Problem);
        AssertBUntouched();
    }
}
