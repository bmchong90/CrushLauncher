'use strict';
const { createHash } = require('node:crypto');

// Only structured question fields and short option labels are eligible. Never
// forward free-form tool inputs, commands, response text or option descriptions.
function clean(value, max) {
  if (typeof value !== 'string' || value.length > 600) return null;
  const s = value.normalize('NFKC').replace(/\s+/g, ' ').trim();
  if (!s || /[\p{C}<>@\\/\x60$|{}=]/u.test(s) ||
      /\b(password|passcode|pin|secret|credential\w*|token\w*|api[ _-]?key|private[ _-]?key|bearer|login|sign[ -]?in|otp|verification code|access code|account|ssn|credit card|address|phone|email|confidential|sensitive)\b/i.test(s) ||
      /\w+\.[a-z]{2,}\b|\d{1,3}(?:\.\d{1,3}){3}|[a-z0-9_-]{24,}|(?:\d[\s().+-]*){6}/i.test(s)) return null;
  const chars = Array.from(s);
  return chars.length <= max ? s : chars.slice(0, max - 1).join('').trimEnd() + '…';
}

function preview(input) {
  const question = clean(input?.question ?? input?.title, 96);
  if (!question) return null;
  const options = Array.isArray(input.options) ? input.options : [];
  const choices = options.slice(0, 2).map(x => clean(typeof x === 'string' ? x : x?.label, 38));
  return choices.includes(null) ? null : { question, options: choices };
}

function decision(key, input) {
  const id = createHash('sha256').update(String(key)).digest('hex').slice(0, 20);
  return { id, ...preview(input) };
}

module.exports = { preview, decision };
