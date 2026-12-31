using System.Text.Json.Nodes;

namespace OneThing.Core.Tests;

/// <summary>Send feedback: tests/fixtures/feedback.json is the same request body and the same answers in C#, Swift, Kotlin and the web app.</summary>
public sealed class FeedbackFixtureTests
{
    private static readonly JsonObject Fixture = JsonNode.Parse(File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "fixtures", "feedback.json")))!.AsObject();

    public static TheoryData<string> Cases() => [.. Fixture["bodies"]!.AsArray().Select(c => c!["name"]!.GetValue<string>())];

    [Theory]
    [MemberData(nameof(Cases))]
    public void Every_app_sends_the_body_the_shared_fixture_says(string name)
    {
        var c = Fixture["bodies"]!.AsArray().Single(x => x!["name"]!.GetValue<string>() == name)!;
        var d = c["draft"]!;
        var v = c["device"]!;
        var draft = new FeedbackDraft(d["kind"]!.GetValue<string>(), d["message"]?.GetValue<string>(), d["contact"]?.GetValue<string>(), d["source"]!.GetValue<string>(), d["clientID"]!.GetValue<string>());
        var device = new FeedbackDevice(v["platform"]!.GetValue<string>(), v["appVersion"]?.GetValue<string>(), v["build"]?.GetValue<string>(),
            v["os"]?.GetValue<string>(), v["device"]?.GetValue<string>(), v["language"]?.GetValue<string>(), v["screen"]?.GetValue<string>());
        var max = c["maxMessage"]?.GetValue<int>() ?? Feedback.MaxMessage;

        var body = Feedback.Body(draft, device, max);

        if (c["body"] is not JsonObject expected)
        {
            Assert.Null(body);
            Assert.Equal(string.Empty, Feedback.CleanMessage(draft.Message, max));
            return;
        }

        Assert.NotNull(body);
        Assert.True(JsonNode.DeepEquals(expected, body), $"{expected.ToJsonString()}\n{body.ToJsonString()}");
        Assert.Equal(expected.Select(p => p.Key), body.Select(p => p.Key));
        Assert.Equal(expected["metadata"]!.AsObject().Select(p => p.Key), body["metadata"]!.AsObject().Select(p => p.Key));
    }

    [Fact]
    public void The_device_facts_are_only_in_the_part_that_is_never_posted_and_the_email_is_public()
    {
        var draft = new FeedbackDraft("bug", "It stops", "reply@example.com", "button", Guid.NewGuid().ToString());
        var body = Feedback.Body(draft, new FeedbackDevice("iOS", "1.0", "7", "iOS 99.1", "iPhone99,9", "tlh-QO", "111x222"))!;

        string[] secrets = ["iOS 99.1", "iPhone99,9", "tlh-QO", "111x222"];
        var kept = body["private"]!.ToJsonString();
        Assert.All(secrets, s => Assert.Contains(s, kept, StringComparison.Ordinal));
        Assert.DoesNotContain("reply@example.com", kept, StringComparison.Ordinal);
        Assert.Equal("reply@example.com", body["contact"]!.GetValue<string>());
        body.Remove("private");
        Assert.All(secrets, s => Assert.DoesNotContain(s, body.ToJsonString(), StringComparison.Ordinal));
        Assert.Equal(["message", "title", "contact", "clientID", "labels", "metadata"], body.Select(p => p.Key));
    }

    [Fact]
    public void Each_answer_from_the_relay_means_what_the_shared_fixture_says()
    {
        foreach (var o in Fixture["outcomes"]!.AsArray())
        {
            var status = o!["status"]?.GetValue<int>();
            Assert.Equal(o["outcome"]!.GetValue<string>(), Feedback.Classify(status).ToString().ToLowerInvariant());
        }
    }

    [Fact]
    public void Only_a_proper_address_or_none_goes_with_a_note()
    {
        foreach (var c in Fixture["contacts"]!.AsArray())
        {
            var text = c!["text"]!.GetValue<string>();
            var ok = c["ok"]!.GetValue<bool>();
            Assert.True(ok == Feedback.IsContactOk(text), c.ToJsonString());
            var body = Feedback.Body(new FeedbackDraft("bug", "Hi", text, "button", Guid.NewGuid().ToString()), new FeedbackDevice("Web", null, null, null, null, null, null))!;
            Assert.Equal(ok && Feedback.CleanContact(text).Length > 0, body.ContainsKey("contact"));
        }

        Assert.True(Feedback.IsContactOk(null));
    }

    [Fact]
    public void Only_the_relays_own_answer_means_the_note_was_sent()
    {
        Assert.NotEmpty(Fixture["replies"]!.AsArray());
        foreach (var r in Fixture["replies"]!.AsArray())
        {
            var outcome = Feedback.Classify(r!["status"]!.GetValue<int>(), r["answer"]!.GetValue<string>());
            Assert.Equal(r["outcome"]!.GetValue<string>(), outcome.ToString(), ignoreCase: true);
        }
    }

    [Fact]
    public void The_relay_its_key_the_kinds_and_the_words_are_the_shared_ones()
    {
        var relay = Fixture["relay"]!;
        Assert.Equal(Feedback.RelayUrl, relay["url"]!.GetValue<string>());
        Assert.Equal(Feedback.PublicKey, relay["publicKey"]!.GetValue<string>());
        Assert.Equal(Feedback.MaxMessage, relay["maxMessage"]!.GetValue<int>());
        Assert.Equal(Feedback.MaxContact, relay["maxContact"]!.GetValue<int>());
        Assert.Equal(Fixture["kinds"]!.AsArray().Select(k => (k!["id"]!.GetValue<string>(), k["label"]!.GetValue<string>())), Feedback.Kinds);
        Assert.Equal(Fixture["sources"]!.AsArray().Select(s => s!.GetValue<string>()), Feedback.Sources);

        var texts = Fixture["texts"]!;
        Assert.Equal(Feedback.Texts.Sent, texts["sent"]!.GetValue<string>());
        Assert.Equal(Feedback.Texts.Retry, texts["retry"]!.GetValue<string>());
        Assert.Equal(Feedback.Texts.Changed, texts["changed"]!.GetValue<string>());
        Assert.Equal(Feedback.Texts.Failed, texts["failed"]!.GetValue<string>());
        Assert.Equal(Feedback.Texts.BadContact, texts["badContact"]!.GetValue<string>());
        Assert.Equal(Feedback.Texts.PublicNotice, texts["publicNotice"]!.GetValue<string>());
        Assert.Equal(Feedback.Texts.FinePrint, texts["finePrint"]!.GetValue<string>());
        Assert.Equal(Feedback.Texts.ContactHint, texts["contactHint"]!.GetValue<string>());
    }

    [Fact]
    public void An_unknown_kind_or_source_is_refused()
    {
        var device = new FeedbackDevice("Web", "1.0.0", null, null, null, null, null);
        Assert.Throws<ArgumentException>(() => Feedback.Body(new FeedbackDraft("rant", "Hi", null, "button", Guid.NewGuid().ToString()), device));
        Assert.Throws<ArgumentException>(() => Feedback.Body(new FeedbackDraft("bug", "Hi", null, "email", Guid.NewGuid().ToString()), device));
    }
}
