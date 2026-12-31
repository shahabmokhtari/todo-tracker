// Send feedback: a bug, an idea or anything else, to the people who make One Thing (it becomes a GitHub issue). The
// sheet sends the note to this computer's One Thing, which passes it to the issues relay: the browser never talks to
// the relay itself. tests/fixtures/feedback.json holds the same words and rules as the iPhone, Mac and Android apps.

export const MAX_MESSAGE = 2000;
/** The counter shows once the note is this close to the limit. */
export const COUNTER_FROM = 200;

export const KINDS = [['bug', 'Bug'], ['idea', 'Idea'], ['other', 'Other']];

export const TEXTS = {
  sent: 'Thanks — we read every note.',
  retry: 'Couldn’t send — check your connection and try again.',
  changed: 'Your note wasn’t sent: an earlier try of it was already taken. Press Send again to send this one as a new note.',
  failed: 'Couldn’t send your note: something went wrong on our side. Please try again later.',
  badContact: 'That email doesn’t look right. Fix it, or leave it empty: you don’t need one.',
  publicNotice: 'Your note will be public, and so will your email if you add one: they’re posted on GitHub, where anyone can read them, with the kind of note, the app version, your platform and how you opened this sheet. Leave out anything private.',
  finePrint: 'We also get your OS version, device model, language and screen size. Those aren’t posted on GitHub.',
  contactHint: 'You don’t need to add one. Only if you’d like a reply: anyone will be able to see it on GitHub.',
};

const SOURCES = ['button', 'shake', 'page', 'qr'];

/**
 * The note as it will be sent: control characters removed (new lines and tabs stay), trimmed, cut to `max` code
 * points, trimmed again. Empty: nothing to send.
 */
export function cleanMessage(text, max = MAX_MESSAGE) {
  // eslint-disable-next-line no-control-regex
  const kept = String(text ?? '').replace(/[\p{Cc}]/gu, (c) => (c === '\n' || c === '\t' ? c : '')).trim();
  return [...kept].slice(0, max).join('').trim();
}

/** The reply address as it will be sent: every control character removed, trimmed; never cut (that's another address). */
export const cleanContact = (text) => String(text ?? '').replace(/[\p{Cc}]/gu, '').trim();

/** The longest reply address taken (the relay takes 254). */
export const MAX_CONTACT = 200;

/** What the relay takes for an address (it refuses the whole note over anything else), without invisible characters. */
const ADDRESS = /^[^\s\p{Z}\p{Cc}\p{Cf}@<>()\[\]\\,;:"`]+@[^\s\p{Z}\p{Cc}\p{Cf}@<>()\[\]\\,;:"`]+\.[^\s\p{Z}\p{Cc}\p{Cf}@<>()\[\]\\,;:"`.]{2,}$/u;

/** Whether the email can go with the note: none at all (it's optional), or one that looks like an address. */
export function isContactOk(text) {
  const contact = cleanContact(text);
  return !contact || (contact.length <= MAX_CONTACT && ADDRESS.test(contact));
}

/** How many characters (code points: an emoji is one) the note has as it will be sent. */
export const messageLength = (text) => [...cleanMessage(text, Infinity)].length;

/** "180 left" once the note is near the limit, else empty. */
export function counterText(text) {
  const left = MAX_MESSAGE - messageLength(text);
  if (left > COUNTER_FROM) return '';
  return left >= 0 ? `${left} left` : `${-left} too many`;
}

/** What an answer means: 2xx sent; no answer (offline), 408, 429 or 5xx try again; 409 another note's id; anything else failed. */
export function classify(status) {
  if (status == null || status === 408 || status === 429 || (status >= 500 && status <= 599)) return 'retry';
  if (status >= 200 && status <= 299) return 'sent';
  if (status === 409) return 'changed';
  return 'failed';
}

/**
 * What One Thing's own answer to a note means. Sent only when it names the note (its reference): an empty answer, or a page
 * from something else, isn't One Thing saying so, and the same note can go again.
 */
export const outcomeOf = (answer) => (typeof answer?.ref === 'string' && answer.ref ? 'sent' : 'retry');

/** What a failed request means. A success that couldn't be read is no sign that the note was taken. */
export function outcomeOfError(err) {
  const outcome = classify(err?.status ?? null);
  return outcome === 'sent' ? 'retry' : outcome;
}

/** How the sheet was opened, from a link (?feedback=shake …); a plain link is the button. */
export const sourceOf = (value) => (SOURCES.includes(value) ? value : 'button');

const newClientId = () => crypto.randomUUID();

/** What makes a note the same one when it's sent again: its kind, and the text and address as they are sent. */
export const tryKey = (kind, message, contact) => JSON.stringify([kind, cleanMessage(message), cleanContact(contact)]);

/**
 * The id to send with. The relay keeps one note per id, so the same note sent again keeps its id; once it was edited
 * after a try (`tried`: that try's key, '' when its id can't be used again) it's another note, with a new one.
 */
export const clientIdFor = (id, tried, key) => (tried == null || tried === key ? id : newClientId());

/** The feedback sheet, in the side panel. */
export async function openFeedback(host, source = 'button') {
  const { h } = host;
  let clientID = newClientId();
  let tried = null;
  let kind = 'bug';
  let sending = false;

  const chips = h('div', { class: 'seg feedback-kinds', role: 'group', 'aria-label': 'What is it?' },
    ...KINDS.map(([id, label]) => h('button', { type: 'button', dataset: { kind: id }, 'aria-pressed': String(id === kind), onclick: () => {
      kind = id;
      chips.querySelectorAll('button').forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.kind === id)));
    } }, label)));
  const message = h('textarea', { id: 'feedback-message', rows: 7, maxlength: MAX_MESSAGE * 2, placeholder: 'What happened, or what would help?', 'aria-describedby': 'feedback-public feedback-counter' });
  const counter = h('span', { id: 'feedback-counter', class: 'muted small feedback-counter', 'aria-live': 'polite' });
  const contact = h('input', { id: 'feedback-contact', type: 'email', autocomplete: 'email', 'aria-describedby': 'feedback-contact-hint' });
  const status = h('p', { class: 'feedback-status small', role: 'status', 'aria-live': 'polite' });
  const send = h('button', { class: 'btn primary', type: 'submit', disabled: true }, host.icon('send', { size: 16 }), 'Send');

  const update = () => {
    counter.textContent = counterText(message.value);
    send.disabled = sending || !cleanMessage(message.value) || messageLength(message.value) > MAX_MESSAGE;
  };
  message.addEventListener('input', update);
  contact.addEventListener('input', () => {
    if (!contact.hasAttribute('aria-invalid')) return;
    contact.removeAttribute('aria-invalid');
    status.textContent = '';
    status.classList.remove('error');
  });

  const form = h('form', { class: 'feedback', novalidate: true },
    h('p', { class: 'muted' }, 'Found a bug, or have an idea? Tell us: every note is read.'),
    chips,
    h('label', { class: 'field' }, h('span', null, 'Your note'), message),
    counter,
    h('p', { class: 'small feedback-public', id: 'feedback-public' }, TEXTS.publicNotice),
    h('label', { class: 'field' }, h('span', null, 'Email (optional)'), contact),
    h('p', { class: 'small', id: 'feedback-contact-hint' }, TEXTS.contactHint),
    h('p', { class: 'muted small feedback-fine-print' }, TEXTS.finePrint),
    status,
    h('div', { class: 'row' }, send));

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (send.disabled) return;
    // Nothing goes out with an address that isn't one: the relay would refuse the note, and a typo would be public.
    if (!isContactOk(contact.value)) {
      status.textContent = TEXTS.badContact;
      status.classList.add('error');
      contact.setAttribute('aria-invalid', 'true');
      contact.focus();
      return;
    }
    sending = true;
    update();
    status.textContent = 'Sending…';
    status.classList.remove('error');
    const key = tryKey(kind, message.value, contact.value);
    clientID = clientIdFor(clientID, tried, key);
    tried = key;
    let outcome;
    try {
      const answer = await host.post('/api/plugins/feedback', {
        kind, message: message.value, publicContact: cleanContact(contact.value), clientID, source,
        language: navigator.language || null, screen: `${window.screen.width}x${window.screen.height}`,
      });
      outcome = outcomeOf(answer);
    } catch (err) {
      // No status: One Thing on this computer didn't answer (it's restarting or closed).
      outcome = outcomeOfError(err);
    }
    sending = false;
    if (outcome === 'changed') tried = '';
    if (outcome === 'sent') {
      host.toast(TEXTS[outcome]);
      host.closePanel();
      return;
    }
    status.textContent = TEXTS[outcome];
    status.classList.add('error');
    update();
  });

  const opened = await host.openPanel('Send feedback', form, { iconName: 'chat' });
  if (opened !== false) message.focus();
}

export function activate(host) {
  // A link from the sidebar, the tray or the browser extension: /?feedback=button opens the sheet.
  const params = new URLSearchParams(location.search);
  if (params.has('feedback')) {
    const source = sourceOf(params.get('feedback'));
    // Opened once: a reload doesn't open it again.
    params.delete('feedback');
    const rest = params.toString();
    history.replaceState(null, '', `${location.pathname}${rest ? `?${rest}` : ''}${location.hash}`);
    openFeedback(host, source);
  }
}
