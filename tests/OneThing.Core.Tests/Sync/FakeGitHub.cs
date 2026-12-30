using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json.Nodes;

namespace OneThing.Core.Tests.Sync;

/// <summary>A GitHub gist API in memory: ETags, 304s, history versions, truncated files.</summary>
internal sealed class FakeGitHub : HttpMessageHandler
{
    private readonly Lock _lock = new();
    private readonly Dictionary<string, (Dictionary<string, string> Files, List<string> History, string Description)> _gists = [];
    private readonly Dictionary<string, bool?> _public = [];

    private readonly Dictionary<string, int> _owner = [];
    private readonly Dictionary<string, string> _created = [];

    /// <summary>Who's signed in: only their gists are listed and can be changed, but any gist opens with its id.</summary>
    public int Account { get; set; } = 1;

    /// <summary>Runs right before a change is written (what happens on github.com in between).</summary>
    public Action? BeforeWrite { get; set; }

    /// <summary>Waited for right before a gist is made (a slow answer).</summary>
    public Func<Task>? BeforeCreate { get; set; }

    /// <summary>Waited for right before the account's gists are listed.</summary>
    public Func<Task>? BeforeList { get; set; }

    /// <summary>The next gist is made, but the answer never arrives.</summary>
    public bool LoseCreated { get; set; }

    /// <summary>No connection.</summary>
    public bool Offline { get; set; }

    /// <summary>Every request that names a gist: "PATCH g1".</summary>
    public List<string> Asked { get; } = [];

    public int Writes { get; private set; }

    /// <summary>Changes who can see a gist, as on github.com (null: GitHub doesn't say).</summary>
    public void SetPublic(string id, bool? value)
    {
        lock (_lock)
        {
            _public[id] = value;
        }
    }

    /// <summary>Another gist with the same name and files, private, made after it (or before it).</summary>
    public void Copy(string id, bool older = false)
    {
        lock (_lock)
        {
            var from = _gists[id];
            var copy = $"g{_gists.Count + 1}";
            _gists[copy] = (new(from.Files), ["v1"], from.Description);
            _public[copy] = false;
            _owner[copy] = Account;
            _created[copy] = older ? "2026-01-01T00:00:00Z" : "2026-01-03T00:00:00Z";
        }
    }

    /// <summary>The person deletes a gist on github.com (or another account is signed in, which doesn't list it).</summary>
    public void Remove(string id)
    {
        lock (_lock)
        {
            _gists.Remove(id);
        }
    }

    public int FullReads { get; private set; }

    public int NotModified { get; private set; }

    public string? Token { get; set; } = "token";

    /// <summary>Files bigger than this come back truncated (with a raw_url).</summary>
    public int TruncateAt { get; set; } = int.MaxValue;

    public IReadOnlyDictionary<string, string> Files(string id)
    {
        lock (_lock)
        {
            return new Dictionary<string, string>(_gists[id].Files);
        }
    }

    /// <summary>Changes a file behind the devices' backs (a damaged or half-written one).</summary>
    public void Replace(string id, string name, string content)
    {
        lock (_lock)
        {
            _gists[id].Files[name] = content;
            _gists[id].History.Insert(0, $"v{_gists[id].History.Count + 1}");
        }
    }

    public IEnumerable<string> Ids
    {
        get
        {
            lock (_lock)
            {
                return [.. _gists.Keys];
            }
        }
    }

    protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
    {
        var body = request.Content is null ? null : JsonNode.Parse(await request.Content.ReadAsStringAsync(cancellationToken));
        if (request.Method == HttpMethod.Post && BeforeCreate is { } wait)
        {
            await wait();
        }

        if (request.Method == HttpMethod.Get && request.RequestUri!.AbsolutePath == "/gists" && BeforeList is { } waitToList)
        {
            await waitToList();
        }

        lock (_lock)
        {
            if (Offline)
            {
                throw new HttpRequestException("No connection (a test).");
            }

            var path = request.RequestUri!.AbsolutePath;
            if (request.RequestUri.Host == "raw.example")
            {
                // Not a GitHub host: the token must not be sent there.
                if (request.Headers.Authorization is not null)
                {
                    return new HttpResponseMessage(HttpStatusCode.BadRequest) { Content = new StringContent("token leaked") };
                }

                var (gistId, name) = (path.Split('/')[1], Uri.UnescapeDataString(path.Split('/')[2]));
                return new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(_gists[gistId].Files[name]) };
            }

            if (request.Headers.Authorization?.Parameter != Token)
            {
                return new HttpResponseMessage(HttpStatusCode.Unauthorized) { Content = new StringContent("{}") };
            }

            if (request.Method == HttpMethod.Get && path == "/user")
            {
                return Json(new JsonObject { ["id"] = Account }, null);
            }

            if (request.Method == HttpMethod.Get && path == "/gists")
            {
                var list = new JsonArray([.. _gists.Where(g => _owner[g.Key] == Account).Select(g => (JsonNode)new JsonObject
                {
                    ["id"] = g.Key,
                    ["description"] = g.Value.Description,
                    ["public"] = _public[g.Key],
                    ["created_at"] = _created.GetValueOrDefault(g.Key, "2026-01-02T00:00:00Z"),
                    ["owner"] = new JsonObject { ["id"] = _owner[g.Key] },
                    ["files"] = new JsonObject([.. g.Value.Files.Keys.Select(f => KeyValuePair.Create(f, (JsonNode?)new JsonObject { ["filename"] = f }))]),
                })]);
                return Json(list, null);
            }

            if (request.Method == HttpMethod.Post && path == "/gists")
            {
                var id = $"g{_gists.Count + 1}";
                _gists[id] = (new Dictionary<string, string>(), [], body!["description"]!.GetValue<string>());
                _public[id] = body["public"]!.GetValue<bool>();
                _owner[id] = Account;
                Writes++;
                Apply(id, body);
                if (LoseCreated)
                {
                    LoseCreated = false;
                    throw new HttpRequestException("The answer was lost (a test).");
                }

                return Json(Gist(id), ETag(id));
            }

            var gist = path["/gists/".Length..];
            Asked.Add($"{request.Method} {gist}");
            if (!_gists.ContainsKey(gist) || (request.Method != HttpMethod.Get && _owner[gist] != Account))
            {
                return new HttpResponseMessage(HttpStatusCode.NotFound) { Content = new StringContent("{}") };
            }

            if (request.Method == HttpMethod.Get)
            {
                if (request.Headers.IfNoneMatch.Any(t => t.Tag == ETag(gist)))
                {
                    NotModified++;
                    return new HttpResponseMessage(HttpStatusCode.NotModified);
                }

                FullReads++;
                return Json(Gist(gist), ETag(gist));
            }

            BeforeWrite?.Invoke();
            BeforeWrite = null;
            Writes++;
            Apply(gist, body!);
            return Json(Gist(gist), ETag(gist));
        }
    }

    private void Apply(string id, JsonNode body)
    {
        foreach (var (name, file) in body["files"]!.AsObject())
        {
            if (file is null)
            {
                _gists[id].Files.Remove(name);
            }
            else
            {
                _gists[id].Files[name] = file["content"]!.GetValue<string>();
            }
        }

        _gists[id].History.Insert(0, $"v{_gists[id].History.Count + 1}");
    }

    private JsonObject Gist(string id)
    {
        var (files, history, description) = _gists[id];
        return new JsonObject
        {
            ["id"] = id,
            ["description"] = description,
            ["public"] = _public[id],
            ["owner"] = new JsonObject { ["id"] = _owner[id] },
            ["files"] = new JsonObject([.. files.Select(f => KeyValuePair.Create(f.Key, (JsonNode?)(f.Value.Length > TruncateAt
                ? new JsonObject { ["content"] = f.Value[..TruncateAt], ["truncated"] = true, ["raw_url"] = $"https://raw.example/{id}/{Uri.EscapeDataString(f.Key)}" }
                : new JsonObject { ["content"] = f.Value, ["truncated"] = false })))]),
            ["history"] = new JsonArray([.. history.Select(v => (JsonNode)new JsonObject { ["version"] = v })]),
        };
    }

    private string ETag(string id) => $"\"{Convert.ToHexStringLower(SHA256.HashData(Encoding.UTF8.GetBytes(string.Join('|', _gists[id].History) + _public[id] + string.Concat(_gists[id].Files.Select(f => f.Key + f.Value)))))[..16]}\"";

    private static HttpResponseMessage Json(JsonNode node, string? etag)
    {
        var response = new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(node.ToJsonString(), Encoding.UTF8, "application/json") };
        if (etag is not null)
        {
            response.Headers.ETag = new System.Net.Http.Headers.EntityTagHeaderValue(etag);
        }

        return response;
    }
}
