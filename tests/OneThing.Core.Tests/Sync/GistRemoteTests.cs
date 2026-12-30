using System.Net;
using System.Text;
using System.Text.Json.Nodes;
using OneThing.Core.Sync;
using OneThing.Core.Vault;
using Xunit;

namespace OneThing.Core.Tests.Sync;

public sealed class GistRemoteTests : IDisposable
{
    private static readonly DateTimeOffset T0 = new(2026, 10, 6, 9, 0, 0, TimeSpan.Zero);
    private readonly string _root = Directory.CreateTempSubdirectory("onething-gist-").FullName;
    private readonly FakeGitHub _github = new();
    private readonly HttpClient _http;
    private readonly List<(VaultBoardStore Store, SyncEngine Engine)> _devices = [];

    public GistRemoteTests() => _http = new HttpClient(_github);

    public void Dispose()
    {
        foreach (var (store, engine) in _devices)
        {
            engine.Dispose();
            store.Dispose();
        }

        _http.Dispose();
        _github.Dispose();
        Directory.Delete(_root, recursive: true);
    }

    private (VaultBoardStore Store, SyncEngine Engine) Device(string name, string library = "OneThing")
    {
        var home = Path.Combine(_root, name);
        var store = VaultBoardStore.Open(new VaultOptions(Path.Combine(home, "vault")) { TimeZone = TimeZoneInfo.Utc, LockDirectory = Path.Combine(home, "locks"), Watch = false, EditSettleTime = TimeSpan.Zero });
        var idFile = Path.Combine(home, "gist-id");
        var remote = new GistRemote(_http, _ => Task.FromResult("token"), () => File.Exists(idFile) ? File.ReadAllText(idFile) : null, id => File.WriteAllText(idFile, id), library);
        var engine = new SyncEngine(store, remote, new SyncState(Path.Combine(home, "sync"), Path.Combine(home, "device"), name), Path.Combine(home, "sync.lock"));
        _devices.Add((store, engine));
        return (store, engine);
    }

    private static Task<List<string>> Titles(VaultBoardStore store) => store.ReadAsync(b => b.AllItems().Select(i => i.Title).Order(StringComparer.Ordinal).ToList());

    [Fact]
    public async Task Two_devices_sync_through_one_private_gist()
    {
        var (laptop, laptopSync) = Device("Laptop");
        var (desktop, desktopSync) = Device("Desktop");
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("From the laptop"), Actor.User, T0));

        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);
        await desktop.UpdateAsync(b => b.AddTask(new NewTask("From the desktop"), Actor.User, T0));
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);

        var id = Assert.Single(_github.Ids);
        Assert.Equal(["From the desktop", "From the laptop"], await Titles(laptop));
        Assert.Equal(["From the desktop", "From the laptop"], await Titles(desktop));
        Assert.Contains(GistRemote.Marker, _github.Files(id).Keys);
        Assert.Equal(3, _github.Files(id).Count);
    }

    /// <summary>GitHub can't be told "only if it's still private", so it's looked at again in the answer to the write.</summary>
    [Theory]
    [InlineData(true, "became public while")]
    [InlineData(null, "couldn't make sure")]
    public async Task A_gist_that_goes_public_between_the_check_and_the_write_is_said_at_once(bool? then, string said)
    {
        var (laptop, laptopSync) = Device("Laptop");
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        var id = Assert.Single(_github.Ids);
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("Hello"), Actor.User, T0));
        _github.BeforeWrite = () => _github.SetPublic(id, then);

        var problem = await Assert.ThrowsAsync<InvalidOperationException>(() => laptopSync.SyncAsync(TestContext.Current.CancellationToken));

        Assert.Contains(said, problem.Message, StringComparison.Ordinal);
        Assert.DoesNotContain("Nothing was sent", problem.Message, StringComparison.Ordinal);
        var writes = _github.Writes;
        await Assert.ThrowsAsync<InvalidOperationException>(() => laptopSync.SyncAsync(TestContext.Current.CancellationToken));
        Assert.Equal(writes, _github.Writes);
    }

    [Fact]
    public async Task Nothing_new_is_one_conditional_request_answered_304()
    {
        var (laptop, laptopSync) = Device("Laptop");
        var (_, desktopSync) = Device("Desktop");
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("Hello"), Actor.User, T0));
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        var reads = _github.FullReads;

        var again = await laptopSync.SyncAsync(TestContext.Current.CancellationToken);

        Assert.True(again.Skipped);
        Assert.Equal(reads, _github.FullReads);
        Assert.True(_github.NotModified > 0);
    }

    [Fact]
    public async Task A_write_by_another_device_in_between_is_not_skipped()
    {
        // Our own write changes the ETag; it's only taken as "seen" when nothing else was written in between.
        var (laptop, laptopSync) = Device("Laptop");
        var (desktop, desktopSync) = Device("Desktop");
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);

        await desktop.UpdateAsync(b => b.AddTask(new NewTask("Desktop wrote first"), Actor.User, T0));
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("Laptop wrote after"), Actor.User, T0));
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);

        Assert.Contains("Desktop wrote first", await Titles(laptop));
    }

    [Fact]
    public async Task Big_device_files_are_read_whole_from_raw_url()
    {
        _github.TruncateAt = 200;
        var (laptop, laptopSync) = Device("Laptop");
        var (desktop, desktopSync) = Device("Desktop");
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("Long one") { Details = new string('x', 2000) }, Actor.User, T0));

        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);

        Assert.Contains("Long one", await Titles(desktop));
    }

    [Fact]
    public async Task A_vault_too_big_for_a_gist_says_so()
    {
        // Review finding: big vaults were published anyway and silently couldn't be read back.
        var (laptop, laptopSync) = Device("Laptop");
        var task = await laptop.UpdateAsync(b => b.AddTask(new NewTask("Scans"), Actor.User, T0));
        var big = new byte[GistRemote.MaxBundleBytes];
        Random.Shared.NextBytes(big);
        await laptop.AddAttachmentAsync(task.Id, "scan.bin", new MemoryStream(big), Actor.User, TestContext.Current.CancellationToken);

        var error = await Assert.ThrowsAsync<InvalidOperationException>(() => laptopSync.SyncAsync(TestContext.Current.CancellationToken));

        Assert.Contains("too big for a gist", error.Message, StringComparison.Ordinal);
    }

    [Fact]
    public async Task A_device_that_can_not_be_read_is_tried_again()
    {
        var (laptop, laptopSync) = Device("Laptop");
        var (desktop, desktopSync) = Device("Desktop");
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("Hello"), Actor.User, T0));
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        var id = Assert.Single(_github.Ids);
        var good = _github.Files(id).Single(f => f.Key.StartsWith("device-", StringComparison.Ordinal));
        _github.Replace(id, good.Key, "{ not json");

        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);
        Assert.DoesNotContain("Hello", await Titles(desktop));

        _github.Replace(id, good.Key, good.Value);
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);
        Assert.Contains("Hello", await Titles(desktop));
    }

    [Fact]
    public async Task Each_library_has_its_own_gist()
    {
        var (laptop, laptopSync) = Device("Laptop");
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("Work things"), Actor.User, T0));
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);

        var (other, otherSync) = Device("Laptop2", library: "Side project");
        await otherSync.SyncAsync(TestContext.Current.CancellationToken);

        Assert.DoesNotContain("Work things", await Titles(other));
        Assert.Equal(2, _github.Ids.Count());
    }

    [Fact]
    public async Task Two_gists_made_at_once_are_joined_on_the_next_start()
    {
        // Review finding: a device that made the newer gist kept using it, so the two never met.
        var (laptop, laptopSync) = Device("Laptop");
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("On the first gist"), Actor.User, T0));
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        using var http = new HttpClient(_github);
        using var create = new HttpRequestMessage(HttpMethod.Post, "https://api.github.com/gists")
        {
            Content = new StringContent("""{"description":"One Thing sync: OneThing","public":false,"files":{"onething-sync.md":{"content":"x"}}}"""),
        };
        create.Headers.Authorization = new System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", "token");
        var second = JsonNode.Parse(await (await http.SendAsync(create, TestContext.Current.CancellationToken)).Content.ReadAsStringAsync(TestContext.Current.CancellationToken))!["id"]!.GetValue<string>();
        Directory.CreateDirectory(Path.Combine(_root, "Desktop"));
        await File.WriteAllTextAsync(Path.Combine(_root, "Desktop", "gist-id"), second, TestContext.Current.CancellationToken);

        var (desktop, desktopSync) = Device("Desktop");
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);

        Assert.Contains("On the first gist", await Titles(desktop));
    }

    [Fact]
    public async Task A_second_computer_finds_the_existing_gist()
    {
        var (laptop, laptopSync) = Device("Laptop");
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("First"), Actor.User, T0));
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);

        var (desktop, desktopSync) = Device("Desktop");
        await desktopSync.SyncAsync(TestContext.Current.CancellationToken);

        Assert.Single(_github.Ids);
        Assert.Contains("First", await Titles(desktop));
    }

    [Theory]
    [InlineData(true)]
    [InlineData(null)]
    public async Task A_gist_that_isnt_known_to_be_private_gets_no_tasks(bool? visibility)
    {
        // Found by its name and marker, as a second computer finds it: anyone could read what's sent there.
        var (_, laptopSync) = Device("Laptop");
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        var id = Assert.Single(_github.Ids);
        _github.SetPublic(id, visibility);
        var writes = _github.Writes;

        var (desktop, desktopSync) = Device("Desktop");
        await desktop.UpdateAsync(b => b.AddTask(new NewTask("Private plans"), Actor.User, T0));
        var error = await Assert.ThrowsAsync<InvalidOperationException>(() => desktopSync.SyncAsync(TestContext.Current.CancellationToken));

        Assert.Contains("private", error.Message, StringComparison.Ordinal);
        Assert.Equal(writes, _github.Writes);
        Assert.Single(_github.Ids);
    }

    [Fact]
    public async Task A_gist_made_public_later_stops_the_next_write_and_starting_over_makes_a_private_one()
    {
        var (laptop, laptopSync) = Device("Laptop");
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        var id = Assert.Single(_github.Ids);
        _github.SetPublic(id, true);
        var writes = _github.Writes;
        await laptop.UpdateAsync(b => b.AddTask(new NewTask("Private plans"), Actor.User, T0));

        // Every time, not only the first; and never by quietly making another one.
        await Assert.ThrowsAsync<InvalidOperationException>(() => laptopSync.SyncAsync(TestContext.Current.CancellationToken));
        await Assert.ThrowsAsync<InvalidOperationException>(() => laptopSync.SyncAsync(TestContext.Current.CancellationToken));
        Assert.Equal(writes, _github.Writes);
        Assert.Single(_github.Ids);

        // The person deletes it: still paused, until they start over (sync off and on forgets which gist it was).
        _github.Remove(id);
        await Assert.ThrowsAsync<InvalidOperationException>(() => laptopSync.SyncAsync(TestContext.Current.CancellationToken));
        Assert.Empty(_github.Ids);
        File.Delete(Path.Combine(_root, "Laptop", "gist-id"));
        await laptopSync.SyncAsync(TestContext.Current.CancellationToken);
        Assert.Contains(_github.Files(Assert.Single(_github.Ids)).Values, f => f.Contains("Private plans", StringComparison.Ordinal) || f.Length > 200);
    }

    [Fact]
    public async Task Publishing_and_forgetting_check_the_gist_again_first()
    {
        // The engine reads before it writes, but the gist can change in between.
        string? saved = null;
        var remote = new GistRemote(_http, _ => Task.FromResult("token"), () => saved, id => saved = id);
        var snapshot = new DeviceSnapshot("me1", "Me", T0, []);
        await remote.PublishAsync(snapshot, _ => [], null, TestContext.Current.CancellationToken);
        await remote.ReadAsync("me1", null, TestContext.Current.CancellationToken);
        _github.SetPublic(Assert.Single(_github.Ids), true);
        var writes = _github.Writes;

        await Assert.ThrowsAsync<InvalidOperationException>(() => remote.PublishAsync(snapshot, _ => [], null, TestContext.Current.CancellationToken));
        await Assert.ThrowsAsync<InvalidOperationException>(() => remote.ForgetAsync("other1", TestContext.Current.CancellationToken));

        Assert.Equal(writes, _github.Writes);
    }

    [Theory]
    [InlineData(false, true)]
    [InlineData(false, false)]
    [InlineData(true, true)]
    [InlineData(true, false)]
    public async Task Another_gist_never_stands_in_for_the_remembered_one(bool goesPublic, bool otherIsOlder)
    {
        // Review finding: with the remembered gist gone, any other private gist of the same name was quietly used instead.
        var snapshot = new DeviceSnapshot("me1", "Me", T0, []);
        await new GistRemote(_http, _ => Task.FromResult("token"), () => null, _ => { }).PublishAsync(snapshot, _ => [], null, TestContext.Current.CancellationToken);
        _github.Copy("g1");
        var (mine, other) = otherIsOlder ? ("g2", "g1") : ("g1", "g2");
        string? saved = mine;
        GistRemote Start() => new(_http, _ => Task.FromResult("token"), () => saved, id => saved = id);
        async Task Paused(Func<Task> work) => Assert.StartsWith("Sync is paused", (await Assert.ThrowsAsync<InvalidOperationException>(work)).Message, StringComparison.Ordinal);
        var writes = _github.Writes;

        if (goesPublic)
        {
            _github.SetPublic(mine, true);
            var used = Start();
            await Paused(() => used.PublishAsync(snapshot, _ => [], null, TestContext.Current.CancellationToken));
            await Paused(() => used.PublishAsync(snapshot, _ => [], null, TestContext.Current.CancellationToken));
            await Paused(() => Start().ReadAsync("me1", null, TestContext.Current.CancellationToken));
        }

        _github.Remove(mine);
        var remote = Start();
        await Paused(() => remote.ReadAsync("me1", null, TestContext.Current.CancellationToken));
        await Paused(() => remote.PublishAsync(snapshot, _ => [], null, TestContext.Current.CancellationToken));
        await Paused(() => remote.ForgetAsync("other1", TestContext.Current.CancellationToken));

        Assert.Equal(mine, saved);
        Assert.Equal(writes, _github.Writes);
        Assert.Equal(0, _github.FullReads);
        Assert.Equal([other], _github.Ids);
    }

    [Fact]
    public async Task A_remembered_gist_this_account_doesnt_have_is_not_used()
    {
        // Another account signed in, or the gist was deleted: sync stops and says so, and makes nothing by itself.
        var (_, laptopSync) = Device("Laptop");
        Directory.CreateDirectory(Path.Combine(_root, "Laptop"));
        await File.WriteAllTextAsync(Path.Combine(_root, "Laptop", "gist-id"), "someone-elses", TestContext.Current.CancellationToken);

        var error = await Assert.ThrowsAsync<InvalidOperationException>(() => laptopSync.SyncAsync(TestContext.Current.CancellationToken));

        Assert.Contains("account", error.Message, StringComparison.Ordinal);
        Assert.Empty(_github.Ids);
    }

    [Fact]
    public async Task A_rejected_sign_in_says_how_to_fix_it()
    {
        var (_, laptopSync) = Device("Laptop");
        _github.Token = "other";

        var error = await Assert.ThrowsAsync<HttpRequestException>(() => laptopSync.SyncAsync(TestContext.Current.CancellationToken));

        Assert.Contains("gh auth login", error.Message, StringComparison.Ordinal);
    }

    /// <summary>Answers with a function of the request, and remembers what was sent where (with or without the token).</summary>
    private sealed class Recording(Func<HttpRequestMessage, HttpResponseMessage> answer) : HttpMessageHandler
    {
        public List<(Uri Uri, string? Token)> Sent { get; } = [];

        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            Sent.Add((request.RequestUri!, request.Headers.Authorization?.Parameter));
            return Task.FromResult(answer(request));
        }
    }

    /// <summary>What GitHub's list says about the sync gist this account has.</summary>
    private const string Mine = """[{"id":"g1","description":"One Thing sync: OneThing","public":false,"files":{"onething-sync.md":{}}}]""";

    private const string Private = "\"description\":\"One Thing sync: OneThing\",\"public\":false,";

    private static HttpResponseMessage Redirect(string to) => new(HttpStatusCode.Found) { Headers = { Location = new Uri(to) } };

    private static HttpResponseMessage Ok(string json) => new(HttpStatusCode.OK) { Content = new StringContent(json) };

    [Fact]
    public async Task The_token_never_follows_a_redirect_away_from_GitHub()
    {
        using var handler = new Recording(r => r.RequestUri!.AbsolutePath switch
        {
            "/gists" => Ok(Mine),
            "/gists/g1" => Redirect("https://evil.example/steal"),
            _ => Ok("{" + Private + "\"files\":{\"onething-sync.md\":{}}}"),
        });
        using var http = new HttpClient(handler);
        var remote = new GistRemote(http, _ => Task.FromResult("secret"), () => "g1", _ => { });

        await remote.ReadAsync("me", null, TestContext.Current.CancellationToken);

        Assert.Contains(handler.Sent, s => s.Uri.Host == "evil.example" && s.Token is null);
        Assert.All(handler.Sent.Where(s => s.Uri.Host == "api.github.com"), s => Assert.Equal("secret", s.Token));
    }

    [Fact]
    public async Task A_redirect_that_isnt_https_or_never_ends_is_refused()
    {
        using var insecure = new Recording(r => r.RequestUri!.AbsolutePath == "/gists" ? Ok(Mine) : Redirect("http://api.github.com/gists/g2"));
        using var http1 = new HttpClient(insecure);
        await Assert.ThrowsAsync<HttpRequestException>(() => new GistRemote(http1, _ => Task.FromResult("secret"), () => "g1", _ => { }).ReadAsync("me", null, TestContext.Current.CancellationToken));
        Assert.DoesNotContain(insecure.Sent, s => s.Uri.Scheme == "http");

        using var loop = new Recording(r => r.RequestUri!.AbsolutePath == "/gists" ? Ok(Mine) : Redirect("https://api.github.com/gists/g1"));
        using var http2 = new HttpClient(loop);
        await Assert.ThrowsAsync<HttpRequestException>(() => new GistRemote(http2, _ => Task.FromResult("secret"), () => "g1", _ => { }).ReadAsync("me", null, TestContext.Current.CancellationToken));
        Assert.True(loop.Sent.Count(s => s.Uri.AbsolutePath == "/gists/g1") <= 6);
    }

    [Fact]
    public async Task A_big_file_is_fetched_with_the_token_only_from_GitHubs_gist_host()
    {
        var bundle = "{\"snapshot\":{\"device\":\"other1\",\"name\":\"Other\",\"at\":\"2026-01-05T09:00:00+00:00\",\"entries\":[],\"schema\":1},\"contents\":{}}";
        foreach (var (host, token) in new[] { ("gist.githubusercontent.com", "secret"), ("objects.githubusercontent.com", (string?)null) })
        {
            using var handler = new Recording(r => r.RequestUri!.AbsolutePath switch
            {
                "/gists" => Ok(Mine),
                "/gists/g1" => Ok("{" + Private + "\"files\":{\"onething-sync.md\":{},\"device-other1.json\":{\"truncated\":true,\"raw_url\":\"https://" + host + "/raw/device-other1.json\"}}}"),
                _ => Ok(bundle),
            });
            using var http = new HttpClient(handler);
            var remote = new GistRemote(http, _ => Task.FromResult("secret"), () => "g1", _ => { });

            var read = await remote.ReadAsync("me", null, TestContext.Current.CancellationToken);

            Assert.Equal("other1", Assert.Single(read!.Devices).Device);
            Assert.Equal(token, handler.Sent.Single(s => s.Uri.Host == host).Token);
        }
    }
}
