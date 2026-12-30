using System.Text;
using System.Text.Json;
using OneThing.Core.Sync;

namespace OneThing.Core.Vault;

/// <summary>What sync needs from the vault: a consistent snapshot of everything that syncs, and a careful apply.</summary>
public sealed partial class VaultBoardStore
{
    // What each synced file hashed to, by its time and size (read under the gate).
    private readonly Dictionary<string, ((DateTime Time, long Size) Stamp, string Hash)> _syncHashes = new(StringComparer.OrdinalIgnoreCase);

    /// <summary>
    /// Everything that syncs, read under the lock after taking in outside edits: task files (keyed by task id, so
    /// renames and moves merge), their rich pages, other files in the vault's folders (attachments, images), the
    /// tabs/labels settings, the Now order and the activity log. Never AGENTS.md or anything hidden.
    /// </summary>
    public async Task<SyncSnapshot> ReadSyncAsync(CancellationToken cancellationToken = default)
    {
        var changed = false;
        SyncSnapshot snapshot;
        await _gate.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            ObjectDisposedException.ThrowIf(_disposed, this);
            using var fileLock = await VaultFiles.AcquireLockAsync(_lockPath, LockTimeout, cancellationToken).ConfigureAwait(false);
            if (_dirty || _reactionPending || DiskDiffers())
            {
                changed = Reload();
            }

            snapshot = BuildSyncSnapshot();
        }
        finally
        {
            _gate.Release();
        }

        if (changed)
        {
            Changed?.Invoke(this, EventArgs.Empty);
        }

        return snapshot;
    }

    /// <summary>
    /// Applies a sync plan under the lock. Every file it touches must still be what the plan was worked out from
    /// (else <see cref="SyncStaleException"/> and nothing is changed); deleted files go to the vault's trash.
    /// </summary>
    public async Task ApplySyncAsync(IReadOnlyList<SyncOp> ops, CancellationToken cancellationToken = default)
    {
        ArgumentNullException.ThrowIfNull(ops);
        bool changed;
        await _gate.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            ObjectDisposedException.ThrowIf(_disposed, this);
            using var fileLock = await VaultFiles.AcquireLockAsync(_lockPath, LockTimeout, cancellationToken).ConfigureAwait(false);
            if (_dirty || _reactionPending || DiskDiffers())
            {
                Reload();
            }

            Verify(ops);
            List<Guid>? order = null;

            // Everything done is undone if a step fails part way (a full disk, a file locked by another app): the
            // vault is never left half synced, and the next sync starts from what it really holds.
            var undo = new Stack<Action>();
            try
            {
                foreach (var op in ops)
                {
                    var full = op.Kind is SyncOpKind.SetConfig or SyncOpKind.SetOrder or SyncOpKind.AppendActivity ? null : VaultFiles.Full(_root, op.Path);
                    switch (op.Kind)
                    {
                        case SyncOpKind.AppendActivity:
                            var activity = Path.Combine(MetaDir, "activity.jsonl");
                            var length = FileLength(activity);
                            AppendActivityLines(op.Content!);
                            undo.Push(() =>
                            {
                                using var stream = new FileStream(activity, FileMode.Open, FileAccess.Write, FileShare.ReadWrite);
                                stream.SetLength(length);
                            });
                            break;
                        case SyncOpKind.Write:
                            var before = File.Exists(full) ? File.ReadAllBytes(full!) : null;
                            // A file the plan expects not to exist yet is never written over if it appeared meanwhile.
                            VaultFiles.WriteAtomic(full!, op.Content!, replace: op.Expected is not null);
                            undo.Push(() =>
                            {
                                if (before is null)
                                {
                                    File.Delete(full!);
                                }
                                else
                                {
                                    VaultFiles.WriteAtomic(full!, before);
                                }
                            });
                            break;
                        case SyncOpKind.Move:
                            var target = VaultFiles.Full(_root, op.To!);
                            Directory.CreateDirectory(Path.GetDirectoryName(target)!);
                            File.Move(full!, target);
                            undo.Push(() => File.Move(target, full!));
                            break;
                        case SyncOpKind.Delete:
                            var trash = TrashPath(Path.GetFileName(full!));
                            File.Move(full!, trash);
                            undo.Push(() => File.Move(trash, full!));
                            break;
                        case SyncOpKind.SetConfig:
                            var config = Path.Combine(MetaDir, "config.json");
                            var previous = File.Exists(config) ? File.ReadAllBytes(config) : null;
                            VaultFiles.WriteAtomic(config, op.Content!);
                            undo.Push(() =>
                            {
                                if (previous is not null)
                                {
                                    VaultFiles.WriteAtomic(config, previous);
                                }
                            });
                            break;
                        case SyncOpKind.SetOrder:
                            order = ParseOrder(op.Content!);
                            break;
                    }
                }
            }
            catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
            {
                while (undo.TryPop(out var step))
                {
                    try
                    {
                        step();
                    }
                    catch (Exception undoFailure) when (undoFailure is IOException or UnauthorizedAccessException)
                    {
                        // Best effort: the next sync sees whatever is there.
                    }
                }

                MarkDirty();
                Reload();
                throw;
            }

            MarkDirty();
            changed = Reload();
            if (order is not null)
            {
                _board.NowOrderList.Clear();
                _board.NowOrderList.AddRange(order.Where(id => _board.Find(id) is not null).Distinct());
                changed |= WriteMetadataIfChanged();
            }
        }
        finally
        {
            _gate.Release();
        }

        if (changed)
        {
            Changed?.Invoke(this, EventArgs.Empty);
        }
    }

    /// <summary>Whether <paramref name="text"/> would be read as a task file at <paramref name="rel"/> (merged text is checked before it's written).</summary>
    public bool IsValidTaskText(string rel, string text)
    {
        try
        {
            ParseText(text, rel);
            return true;
        }
        catch (VaultFormatException)
        {
            return false;
        }
    }

    /// <summary>A path from another device is only ever a file inside the vault's own folders, with a name every system keeps as is.</summary>
    internal static bool IsSyncablePath(string rel) =>
        rel.Length > 0 && rel.Length < 400 && rel.Contains('/', StringComparison.Ordinal) && !rel.Contains('\\', StringComparison.Ordinal)
        && !rel.Contains(':', StringComparison.Ordinal) && !rel.EndsWith(".tmp", StringComparison.OrdinalIgnoreCase)
        && rel.Split('/').All(s => s.Length > 0 && s != ".." && s[0] != '.' && s.Trim().Length == s.Length && !s.EndsWith('.')
            && Encoding.UTF8.GetByteCount(s) <= MaxNameBytes
            && s.IndexOfAny(InvalidNameChars) < 0 && !ReservedName().IsMatch(s));

    /// <summary>The longest file or folder name every system takes, in UTF-8 bytes (ext4, APFS and the phones' file systems allow 255).</summary>
    internal const int MaxNameBytes = 255;

    // Windows' file name rules, on every system (a name another computer can't write would never sync): elsewhere
    // GetInvalidFileNameChars lists only '\0' and '/', so the control characters are spelled out.
    private static readonly char[] InvalidNameChars = [.. Path.GetInvalidFileNameChars(), .. Enumerable.Range(0, 32).Select(c => (char)c), '<', '>', ':', '"', '|', '?', '*'];

    [System.Text.RegularExpressions.GeneratedRegex(@"^(CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9])(\..*)?$", System.Text.RegularExpressions.RegexOptions.IgnoreCase)]
    private static partial System.Text.RegularExpressions.Regex ReservedName();

    private SyncSnapshot BuildSyncSnapshot()
    {
        // A task file that can't be read has no task id to be listed under: left out (or listed as a plain file), the
        // other devices would take its task as deleted and trash their copy. Sync waits until it's fixed.
        if (_caches.Files.FirstOrDefault(f => f.Value.Good is null) is { Key: not null } unreadable)
        {
            throw new IOException($"\"{unreadable.Key}\" can't be read ({unreadable.Value.Error}). Sync waits until it's fixed, so your other devices keep the task.");
        }

        var entries = new Dictionary<string, SyncEntry>(StringComparer.Ordinal);
        var memory = new Dictionary<string, byte[]>(StringComparer.Ordinal);
        var covered = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var held = new List<SyncHeld>();
        void Add(string key, string rel)
        {
            var full = VaultFiles.Full(_root, rel);
            var info = new FileInfo(full);
            if (!info.Exists)
            {
                return;
            }

            // Here but not shareable: listed as held, so the other devices keep theirs (left out, it would look deleted).
            var why = !IsSyncablePath(rel) ? "its name has characters other devices can't use; rename it to sync it again"
                : info.Length > SyncLimits.MaxFileBytes ? "it's bigger than 50 MB"
                : info.Attributes.HasFlag(FileAttributes.ReparsePoint) ? "it's a link to somewhere else"
                : null;
            if (why is not null)
            {
                held.Add(new SyncHeld(key, rel, why));
                covered.Add(rel);
                return;
            }

            // Files are only read again when their time or size changed (sync looks every minute).
            var stamp = (info.LastWriteTimeUtc, info.Length);
            ((DateTime, long) Stamp, string Hash) known;
            lock (_syncHashes)
            {
                if (!_syncHashes.TryGetValue(rel, out known) || known.Stamp != stamp)
                {
                    known = (stamp, SyncHash.Of(File.ReadAllBytes(full)));
                    _syncHashes[rel] = known;
                }
            }

            entries[key] = new SyncEntry(key, rel, known.Hash);
            covered.Add(rel);
            seen.Add(rel);
        }

        foreach (var (id, rel) in _caches.Paths)
        {
            Add(SyncKeys.Task(id), rel);
            Add(SyncKeys.Rich(id), Path.ChangeExtension(rel, ".html"));
        }

        foreach (var rel in SyncableFiles().Where(r => !covered.Contains(r)))
        {
            Add(SyncKeys.File(rel), rel);
        }

        void Remember(string key, string path, byte[] bytes)
        {
            entries[key] = new SyncEntry(key, path, SyncHash.Of(bytes));
            memory[key] = bytes;
        }

        if (_configProblem is not null)
        {
            // Settings that can't be read don't sync (another device would take them, or merge against nothing).
            held.Add(new SyncHeld(SyncKeys.Config, SyncKeys.ConfigPath, "your tabs and labels settings can't be read"));
        }
        else if (File.Exists(Path.Combine(MetaDir, "config.json")))
        {
            Remember(SyncKeys.Config, SyncKeys.ConfigPath, File.ReadAllBytes(Path.Combine(MetaDir, "config.json")));
        }

        Remember(SyncKeys.Order, SyncKeys.OrderPath, OrderBytes(_board.NowOrder));
        var activity = new FileInfo(Path.Combine(MetaDir, "activity.jsonl"));
        if (activity.Exists)
        {
            // The log only grows (and can be long): hashed again only when its size or time changed, read only to merge.
            var stamp = (activity.LastWriteTimeUtc, activity.Length);
            ((DateTime, long) Stamp, string Hash) known;
            lock (_syncHashes)
            {
                if (!_syncHashes.TryGetValue(SyncKeys.ActivityPath, out known) || known.Stamp != stamp)
                {
                    known = (stamp, SyncHash.Of(File.ReadAllBytes(activity.FullName)));
                    _syncHashes[SyncKeys.ActivityPath] = known;
                }
            }

            entries[SyncKeys.Activity] = new SyncEntry(SyncKeys.Activity, SyncKeys.ActivityPath, known.Hash);
            seen.Add(SyncKeys.ActivityPath);
        }

        lock (_syncHashes)
        {
            foreach (var gone in _syncHashes.Keys.Where(k => !seen.Contains(k)).ToList())
            {
                _syncHashes.Remove(gone);
            }
        }

        var root = _root;
        var hashes = _syncHashes;
        return new SyncSnapshot(entries, e =>
        {
            if (memory.TryGetValue(e.Key, out var bytes))
            {
                return bytes;
            }

            var full = VaultFiles.Full(root, e.Path);
            var content = File.Exists(full) ? File.ReadAllBytes(full) : [];
            if (SyncHash.Of(content) == e.Hash)
            {
                return content;
            }

            // Changed without a new time or size (rare): hash it again next time.
            lock (hashes)
            {
                hashes.Remove(e.Path);
            }

            throw new SyncStaleException($"{e.Path} changed.");
        }) { Held = held };
    }

    /// <summary>Files in the vault's folders (never root-level files like AGENTS.md, hidden ones, links that lead elsewhere, or what's in an unfinished copy, wherever it was moved).</summary>
    private IEnumerable<string> SyncableFiles()
    {
        static bool Plain(FileSystemInfo i) => !i.Name.StartsWith('.') && !i.Attributes.HasFlag(FileAttributes.ReparsePoint);
        var pending = new Stack<DirectoryInfo>(Directory.Exists(_root) ? new DirectoryInfo(_root).EnumerateDirectories().Where(Plain) : []);
        while (pending.Count > 0)
        {
            var dir = pending.Pop();
            if (IsUnfinishedCopy(dir.FullName))
            {
                continue;
            }

            foreach (var file in dir.EnumerateFiles().Where(Plain))
            {
                var rel = VaultFiles.Relative(_root, file.FullName);
                if (IsSyncablePath(rel))
                {
                    yield return rel;
                }
            }

            foreach (var sub in dir.EnumerateDirectories().Where(Plain))
            {
                pending.Push(sub);
            }
        }
    }

    /// <summary>Writing through a link (junction, symlink) could reach outside the vault: refused. So is an unfinished copy.</summary>
    private void EnsureInsideVault(string rel)
    {
        EnsureNotInUnfinishedCopy(rel);
        var dir = new DirectoryInfo(Path.GetDirectoryName(VaultFiles.Full(_root, rel))!);
        var root = Path.TrimEndingDirectorySeparator(Path.GetFullPath(_root));
        for (var d = dir; d is not null && d.FullName.Length > root.Length; d = d.Parent)
        {
            if (d.Exists && d.Attributes.HasFlag(FileAttributes.ReparsePoint))
            {
                throw new InvalidDataException($"Sync refused to write through a link: {rel}");
            }
        }

        var file = new FileInfo(VaultFiles.Full(_root, rel));
        if (file.Exists && file.Attributes.HasFlag(FileAttributes.ReparsePoint))
        {
            throw new InvalidDataException($"Sync refused to write through a link: {rel}");
        }
    }

    private static byte[] OrderBytes(IEnumerable<Guid> ids) => Encoding.UTF8.GetBytes(JsonSerializer.Serialize(ids.Select(i => i.ToString())));

    private static List<Guid> ParseOrder(byte[] content)
    {
        try
        {
            return (JsonSerializer.Deserialize<List<string>>(content) ?? []).Select(s => Guid.TryParse(s, out var id) ? id : Guid.Empty).Where(id => id != Guid.Empty).ToList();
        }
        catch (JsonException)
        {
            return [];
        }
    }

    /// <summary>Checks the plan against the files as they are now (moves and writes in order); nothing is written yet.</summary>
    private void Verify(IReadOnlyList<SyncOp> ops)
    {
        var known = new Dictionary<string, string?>(StringComparer.OrdinalIgnoreCase);
        string? Current(string rel)
        {
            if (!known.TryGetValue(rel, out var hash))
            {
                var full = VaultFiles.Full(_root, rel);
                hash = File.Exists(full) ? SyncHash.Of(File.ReadAllBytes(full)) : null;
                known[rel] = hash;
            }

            return hash;
        }

        void Expect(string rel, string? expected)
        {
            if (Current(rel) != expected)
            {
                throw new SyncStaleException($"{rel} changed while syncing.");
            }
        }

        foreach (var op in ops)
        {
            if (op.Kind is SyncOpKind.Write or SyncOpKind.Move or SyncOpKind.Delete && !IsSyncablePath(op.Path))
            {
                throw new InvalidDataException($"Sync refused an unsafe path: {op.Path}");
            }

            if (op.Kind is SyncOpKind.Write or SyncOpKind.Move or SyncOpKind.Delete)
            {
                EnsureInsideVault(op.Path);
                if (op.To is not null && IsSyncablePath(op.To))
                {
                    EnsureInsideVault(op.To);
                }
            }

            switch (op.Kind)
            {
                case SyncOpKind.Write:
                    Expect(op.Path, op.Expected);
                    known[op.Path] = SyncHash.Of(op.Content!);
                    break;
                case SyncOpKind.Move:
                    if (op.To is null || !IsSyncablePath(op.To))
                    {
                        throw new InvalidDataException($"Sync refused an unsafe path: {op.To}");
                    }

                    Expect(op.Path, op.Expected);
                    if (!string.Equals(op.To, op.Path, StringComparison.OrdinalIgnoreCase))
                    {
                        Expect(op.To, null);
                    }

                    known[op.To] = op.Expected;
                    known[op.Path] = null;
                    break;
                case SyncOpKind.Delete:
                    Expect(op.Path, op.Expected);
                    known[op.Path] = null;
                    break;
                case SyncOpKind.SetConfig:
                    var config = Path.Combine(MetaDir, "config.json");
                    if ((File.Exists(config) ? SyncHash.Of(File.ReadAllBytes(config)) : null) != op.Expected)
                    {
                        throw new SyncStaleException("The settings changed while syncing.");
                    }

                    break;
                case SyncOpKind.SetOrder:
                    if (op.Expected is not null && SyncHash.Of(OrderBytes(_board.NowOrder)) != op.Expected)
                    {
                        throw new SyncStaleException("The Now order changed while syncing.");
                    }

                    break;
            }
        }
    }

    /// <summary>Appends whole lines another device logged (never glued onto a torn last line).</summary>
    private void AppendActivityLines(byte[] lines)
    {
        var path = Path.Combine(MetaDir, "activity.jsonl");
        Directory.CreateDirectory(MetaDir);
        using var stream = new FileStream(path, FileMode.OpenOrCreate, FileAccess.ReadWrite, FileShare.ReadWrite);
        if (stream.Length > 0)
        {
            stream.Seek(-1, SeekOrigin.End);
            if (stream.ReadByte() != '\n')
            {
                stream.WriteByte((byte)'\n');
            }
        }

        stream.Seek(0, SeekOrigin.End);
        stream.Write(lines);
    }
}
