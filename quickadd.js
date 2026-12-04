// Schnelleingabe wie in der Android-App (QuickAddParser.kt): "2 l Milch" -> { qty: 2, unit: "l", name: "Milch" }.
const UNITS = [
  'kg', 'g', 'mg', 'l', 'ml', 'stk', 'stück', 'pack', 'packung', 'packungen', 'dose', 'dosen',
  'flasche', 'flaschen', 'becher', 'glas', 'gläser', 'bund', 'beutel',
];
const PATTERN = new RegExp(`^(\\d+(?:[.,]\\d+)?)\\s*(?:x|×)?\\s*(?:(${UNITS.join('|')})\\.?\\s+)?(.+)$`, 'iu');

/** Arabisch-indische Ziffern (٠-٩, ۰-۹) in 0-9 umwandeln. */
export function normalizeDigits(input) {
  return input
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06F0));
}

export function parseQuickAdd(input) {
  const text = normalizeDigits(String(input ?? '')).trim().replace(/\s+/g, ' ');
  if (!text) return null;
  const m = text.match(PATTERN);
  if (!m) return { qty: 1, unit: null, name: text };
  const qty = parseFloat(m[1].replace(',', '.'));
  const name = m[3].trim();
  if (!(qty > 0) || !name) return { qty: 1, unit: null, name: text };
  return { qty, unit: m[2] || null, name };
}

/** Menge ohne überflüssige Nachkommastellen: 2 -> "2", 1.5 -> "1,5". */
export function formatQty(qty) {
  const n = Number(qty);
  return Number.isInteger(n) ? String(n) : String(n).replace('.', ',');
}
