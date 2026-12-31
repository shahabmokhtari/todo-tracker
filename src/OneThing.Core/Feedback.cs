using System.Globalization;
using System.Text;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;

namespace OneThing.Core;

/// <summary>What the person wrote in the feedback sheet: a kind (bug, idea, other), the note, an optional email.</summary>
/// <param name="Source">How the sheet was opened: button, shake, page or qr.</param>
/// <param name="ClientId">The same when the same note is sent again (the relay keeps it once); a new one once it was edited.</param>
public sealed record FeedbackDraft(string Kind, string? Message, string? Contact, string Source, string ClientId);

/// <summary>Coarse facts about the app and device sent with feedback (never anything from the tasks, no ids).</summary>
public sealed record FeedbackDevice(string Platform, string? AppVersion, string? Build, string? Os, string? Device, string? Language, string? Screen);

/// <summary>What an answer from the relay means for the sheet.</summary>
public enum FeedbackOutcome
{
    /// <summary>Filed (or already filed): say thanks and close.</summary>
    Sent,

    /// <summary>Offline, too many notes or the relay is down: keep the draft and try again with the same id.</summary>
    Retry,

    /// <summary>The relay has another note with this id (an earlier try did arrive): keep the draft, for a new id.</summary>
    Changed,

    /// <summary>Refused: say something went wrong.</summary>
    Failed,
}

/// <summary>
/// Send feedback: a note becomes a GitHub issue through the shared relay at issues.awesomehq.app, with its public key
/// (no GitHub token in any app). The same rules in Swift and Kotlin; tests/fixtures/feedback.json checks all of them.
/// </summary>
public static partial class Feedback
{
    public const string RelayUrl = "https://issues.awesomehq.app/v1/issues";

    /// <summary>The relay's public key for One Thing: it can only open new issues in this repository, so it's not a secret.</summary>
    public const string PublicKey = "pk_gGPPMjRSsuHaXRdgdXvUevvL";

    public const int MaxMessage = 2000;

    /// <summary>The longest reply address taken (the relay takes 254).</summary>
    public const int MaxContact = 200;

    public static IReadOnlyList<(string Id, string Label)> Kinds { get; } = [("bug", "Bug"), ("idea", "Idea"), ("other", "Other")];

    public static IReadOnlyList<string> Sources { get; } = ["button", "shake", "page", "qr"];

    /// <summary>The words every sheet shows.</summary>
    public static class Texts
    {
        public const string Sent = "Thanks — we read every note.";
        public const string Retry = "Couldn’t send — check your connection and try again.";
        public const string Changed = "Your note wasn’t sent: an earlier try of it was already taken. Press Send again to send this one as a new note.";
        public const string Failed = "Couldn’t send your note: something went wrong on our side. Please try again later.";
        /// <summary>Said before anything is sent: the relay would refuse the whole note over it.</summary>
        public const string BadContact = "That email doesn’t look right. Fix it, or leave it empty: you don’t need one.";
        /// <summary>Shown with the note, before Send: what becomes public.</summary>
        public const string PublicNotice = "Your note will be public, and so will your email if you add one: they’re posted on GitHub, where anyone can read them, with the kind of note, the app version, your platform and how you opened this sheet. Leave out anything private.";
        public const string FinePrint = "We also get your OS version, device model, language and screen size. Those aren’t posted on GitHub.";
        public const string ContactHint = "You don’t need to add one. Only if you’d like a reply: anyone will be able to see it on GitHub.";

        public static string For(FeedbackOutcome outcome) => outcome switch
        {
            FeedbackOutcome.Sent => Sent,
            FeedbackOutcome.Retry => Retry,
            FeedbackOutcome.Changed => Changed,
            _ => Failed,
        };
    }

    /// <summary>
    /// The note as sent: control characters removed (new lines and tabs stay), trimmed, cut to
    /// <paramref name="maxMessage"/> code points and trimmed again. Empty: nothing to send.
    /// </summary>
    public static string CleanMessage(string? text, int maxMessage = MaxMessage)
    {
        if (string.IsNullOrEmpty(text))
        {
            return string.Empty;
        }

        var kept = new StringBuilder(text.Length);
        foreach (var c in text)
        {
            if (c is '\n' or '\t' || !char.IsControl(c))
            {
                kept.Append(c);
            }
        }

        var trimmed = kept.ToString().Trim();
        var cut = new StringBuilder();
        var count = 0;
        foreach (var rune in trimmed.EnumerateRunes())
        {
            if (count++ == maxMessage)
            {
                break;
            }

            cut.Append(rune.ToString());
        }

        return cut.ToString().Trim();
    }

    /// <summary>
    /// The reply address as sent: every control character removed (new lines and tabs too) and trimmed. Empty: none.
    /// Never cut: that would be another address.
    /// </summary>
    public static string CleanContact(string? text) => new string([.. (text ?? string.Empty).Where(c => !char.IsControl(c))]).Trim();

    /// <summary>Whether the email can go with the note: none at all (it's optional), or one that looks like an address.</summary>
    public static bool IsContactOk(string? text) =>
        CleanContact(text) is var contact && (contact.Length == 0 || (contact.Length <= MaxContact && Address().IsMatch(contact)));

    /// <summary>What the relay takes for an address (it answers 400 to anything else), without invisible characters.</summary>
    [GeneratedRegex(@"^[^\s\p{Z}\p{Cc}\p{Cf}@<>()\[\]\\,;:""`]+@[^\s\p{Z}\p{Cc}\p{Cf}@<>()\[\]\\,;:""`]+\.[^\s\p{Z}\p{Cc}\p{Cf}@<>()\[\]\\,;:""`.]{2,}$", RegexOptions.CultureInvariant)]
    private static partial Regex Address();

    /// <summary>How many code points the note has as it would be sent (for the counter near the limit).</summary>
    public static int Length(string? text) => CleanMessage(text, int.MaxValue).EnumerateRunes().Count();

    /// <summary>The longest issue title GitHub takes, in code points.</summary>
    public const int MaxTitle = 256;

    /// <summary>
    /// "&lt;prefix&gt;&lt;the note's first line, trimmed&gt;"; longer than <see cref="MaxTitle"/> code points: cut to one
    /// less, trimmed, and ended with "…". The whole note is in the issue's body.
    /// </summary>
    public static string Title(string prefix, string message)
    {
        ArgumentNullException.ThrowIfNull(prefix);
        ArgumentNullException.ThrowIfNull(message);
        var title = prefix + message.Split('\n')[0].Trim();
        return title.EnumerateRunes().Count() <= MaxTitle
            ? title
            : string.Concat(title.EnumerateRunes().Take(MaxTitle - 1).Select(r => r.ToString())).TrimEnd() + "…";
    }

    /// <summary>
    /// The request body for the relay, or null when there's nothing to send. The relay posts everything at the top level
    /// on GitHub, for anyone to read, the email too (as Reply-to; the sheet says so, and one that isn't an address stays
    /// out). The device facts go only in <c>private</c>, which is never posted (a relay that doesn't know it ignores it).
    /// </summary>
    /// <exception cref="ArgumentException">An unknown kind or source.</exception>
    public static JsonObject? Body(FeedbackDraft draft, FeedbackDevice device, int maxMessage = MaxMessage)
    {
        ArgumentNullException.ThrowIfNull(draft);
        ArgumentNullException.ThrowIfNull(device);
        var kind = Kinds.FirstOrDefault(k => k.Id == draft.Kind);
        if (kind.Id is null)
        {
            throw new ArgumentException($"Unknown kind of feedback: {draft.Kind}.", nameof(draft));
        }

        if (!Sources.Contains(draft.Source))
        {
            throw new ArgumentException($"Unknown source of feedback: {draft.Source}.", nameof(draft));
        }

        var message = CleanMessage(draft.Message, maxMessage);
        if (message.Length == 0)
        {
            return null;
        }

        var platform = device.Platform.ToLowerInvariant();
        var body = new JsonObject
        {
            ["message"] = message,
            ["title"] = Title($"{kind.Label} · {device.Platform}: ", message),
        };
        if (CleanContact(draft.Contact) is { Length: > 0 } contact && IsContactOk(contact))
        {
            body["contact"] = contact;
        }

        body["clientID"] = draft.ClientId;
        body["labels"] = new JsonArray($"kind:{kind.Id}", $"platform:{platform}", $"source:{draft.Source}");
        var metadata = new JsonObject();
        var facts = new JsonObject();
        static void Add(JsonObject to, string key, string? value)
        {
            if (!string.IsNullOrWhiteSpace(value))
            {
                to[key] = value;
            }
        }

        Add(metadata, "Platform", platform);
        Add(metadata, "App version", string.IsNullOrWhiteSpace(device.AppVersion) ? null : string.IsNullOrWhiteSpace(device.Build) ? device.AppVersion : $"{device.AppVersion} ({device.Build})");
        Add(metadata, "Source", draft.Source);
        body["metadata"] = metadata;

        Add(facts, "OS", device.Os);
        Add(facts, "Device", device.Device);
        Add(facts, "Language", device.Language);
        Add(facts, "Screen", device.Screen);
        if (facts.Count > 0)
        {
            body["private"] = new JsonObject { ["metadata"] = facts };
        }

        return body;
    }

    /// <summary>What the relay's answer means: 2xx sent; no answer, 408, 429 or 5xx try again; 409 another note's id; anything else failed.</summary>
    public static FeedbackOutcome Classify(int? status) => status switch
    {
        null or 408 or 429 or >= 500 and <= 599 => FeedbackOutcome.Retry,
        >= 200 and <= 299 => FeedbackOutcome.Sent,
        409 => FeedbackOutcome.Changed,
        _ => FeedbackOutcome.Failed,
    };

    /// <summary>
    /// The same, with what the answer says. Sent only with the relay's <c>ref</c>: a Wi-Fi's sign-in page answers 200 too.
    /// </summary>
    public static FeedbackOutcome Classify(int? status, string? answer)
    {
        var outcome = Classify(status);
        if (outcome != FeedbackOutcome.Sent)
        {
            return outcome;
        }

        JsonObject? said;
        try
        {
            said = JsonNode.Parse(answer ?? string.Empty) as JsonObject;
        }
        catch (System.Text.Json.JsonException)
        {
            said = null;
        }

        return said?["ref"] is JsonValue value && value.TryGetValue(out string? text) && text.Length > 0 ? FeedbackOutcome.Sent : FeedbackOutcome.Retry;
    }

    /// <summary>The platform name in titles and labels for the OS this process runs on.</summary>
    public static string ThisPlatform() =>
        OperatingSystem.IsWindows() ? "Windows" : OperatingSystem.IsMacOS() ? "macOS" : OperatingSystem.IsLinux() ? "Linux" : "Web";

    /// <summary>"Windows 10.0.26100", "macOS 15.1", "Linux 6.8.0": the OS and its version, nothing more.</summary>
    public static string ThisOs()
    {
        var v = Environment.OSVersion.Version;
        var parts = new[] { v.Major, v.Minor, v.Build }.Where(p => p >= 0).Select(p => p.ToString(CultureInfo.InvariantCulture));
        return $"{ThisPlatform()} {string.Join('.', parts)}";
    }
}
