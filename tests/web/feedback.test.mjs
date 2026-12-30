import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { cleanMessage, messageLength, counterText, classify, sourceOf, tryKey, clientIdFor, outcomeOf, outcomeOfError, KINDS, TEXTS, MAX_MESSAGE } from '../../src/OneThing.Server/wwwroot/js/plugins/feedback.js';

const fixture = JSON.parse(readFileSync(new URL('../fixtures/feedback.json', import.meta.url), 'utf8'));

test('the sheet cleans the note the way every app does (tests/fixtures/feedback.json)', () => {
  for (const c of fixture.bodies) {
    const max = c.maxMessage ?? MAX_MESSAGE;
    assert.equal(cleanMessage(c.draft.message, max), c.body?.message ?? '', c.name);
  }
});

test('each answer means what the shared fixture says: sent, try again, or failed', () => {
  for (const o of fixture.outcomes) assert.equal(classify(o.status), o.outcome, String(o.status));
  // One Thing on this computer couldn't be reached at all (fetch threw): try again too.
  assert.equal(classify(undefined), 'retry');
});

test('only an answer that names the note means it was sent, and a reply is only promised when it says so', () => {
  for (const answer of [null, undefined, '', '<html>', [], {}, { ref: null }, { ref: '' }, { ref: 7 }, { status: 'queued', noReply: false }]) {
    assert.equal(outcomeOf(answer, 'a@example.com'), 'retry', JSON.stringify(answer));
  }
  assert.equal(outcomeOf({ ref: 'IS-1', noReply: false }, 'a@example.com'), 'sent');
  assert.equal(outcomeOf({ ref: 'IS-1', noReply: true }, 'a@example.com'), 'sentNoReply');
  assert.equal(outcomeOf({ ref: 'IS-1' }, 'a@example.com'), 'sentNoReply');
  assert.equal(outcomeOf({ ref: 'IS-1' }, ' '), 'sent');
});

test('a success that can’t be read isn’t a note that was sent', () => {
  for (const status of [200, 202]) assert.equal(outcomeOfError({ status }), 'retry');
  assert.equal(outcomeOfError({ status: 409 }), 'changed');
  assert.equal(outcomeOfError({ status: 422 }), 'failed');
  assert.equal(outcomeOfError(new TypeError('x')), 'retry');
});

test('a retry keeps its id only while it is the same note (tests/fixtures/feedback.json)', () => {
  for (const c of fixture.tries) {
    let id = 'first';
    let tried = null;
    for (const [i, s] of c.steps.entries()) {
      const key = tryKey(s.kind, s.message, s.contact);
      const next = clientIdFor(id, tried, key);
      assert.equal(next !== id, s.newId, `${c.name}, try ${i + 1}`);
      id = next;
      tried = s.outcome === 'changed' ? '' : key;
    }
  }
});

test('the words, kinds and limit are the shared ones', () => {
  assert.deepEqual(TEXTS, fixture.texts);
  assert.deepEqual(KINDS.map(([id, label]) => ({ id, label })), fixture.kinds);
  assert.equal(MAX_MESSAGE, fixture.relay.maxMessage);
});

test('the counter shows only near the limit, and counts an emoji as one', () => {
  assert.equal(counterText('Hello'), '');
  assert.equal(counterText('a'.repeat(1800)), '200 left');
  assert.equal(counterText('😀'.repeat(1999)), '1 left');
  assert.equal(counterText('a'.repeat(2003)), '3 too many');
  assert.equal(messageLength('😀😀 '), 2);
});

test('a link says how the sheet was opened; anything else is the button', () => {
  assert.equal(sourceOf('shake'), 'shake');
  assert.equal(sourceOf('1'), 'button');
  assert.equal(sourceOf(''), 'button');
  assert.deepEqual(fixture.sources.map(sourceOf), fixture.sources);
});
