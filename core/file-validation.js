export const ALLOWED_COMIC_EXTENSIONS = Object.freeze(['cbz', 'cbr', 'zip', 'pdf']);

export const BLOCKED_EXTENSIONS = Object.freeze([
  'exe', 'apk', 'sh', 'bat', 'cmd', 'msi', 'ps1', 'vbs', 'js', 'mjs', 'cjs',
  'jar', 'html', 'htm', 'svg', 'php', 'py', 'rb', 'pl', 'dmg', 'pkg', 'deb',
  'rpm', 'bin', 'dll', 'so', 'dylib', 'app', 'scr', 'com', 'pif', 'lnk', 'iso', 'img',
]);

export const ALLOWED_COMIC_MIMES = Object.freeze([
  'application/vnd.comicbook+zip',
  'application/x-cbz',
  'application/zip',
  'application/vnd.comicbook-rar',
  'application/x-cbr',
  'application/x-rar-compressed',
  'application/vnd.rar',
  'application/pdf',
]);

export const UNSUPPORTED_FILE_MESSAGE =
  'Unsupported file type. Only .cbz, .cbr, .zip, and .pdf comic files are allowed.';

const ALLOWED_EXT_SET = new Set(ALLOWED_COMIC_EXTENSIONS);
const BLOCKED_EXT_SET = new Set(BLOCKED_EXTENSIONS);
const ALLOWED_MIME_SET = new Set(ALLOWED_COMIC_MIMES);

const WINDOWS_RESERVED_RE = /^(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$/i;

function toUint8Array(input) {
  if (!input) return null;
  if (input instanceof Uint8Array) return input;
  if (input instanceof ArrayBuffer) return new Uint8Array(input);
  if (ArrayBuffer.isView(input)) {
    return new Uint8Array(input.buffer, input.byteOffset, input.byteLength);
  }
  return null;
}

export function extractFileExtension(nameOrUrl) {
  const raw = String(nameOrUrl || '').trim();
  if (!raw) return '';
  let pathPart = raw;
  if (/^[a-z][a-z0-9+.-]*:\/\//i.test(raw)) {
    try {
      pathPart = new URL(raw).pathname || raw;
    } catch {
      pathPart = raw;
    }
  }
  pathPart = pathPart.split('?')[0].split('#')[0].replace(/\\/g, '/');
  const lastSegment = pathPart.split('/').pop() || '';
  const dotIdx = lastSegment.lastIndexOf('.');
  if (dotIdx <= 0 || dotIdx === lastSegment.length - 1) return '';
  return lastSegment.slice(dotIdx + 1).toLowerCase().trim();
}

export function isBlockedExtension(nameOrUrl) {
  const ext = extractFileExtension(nameOrUrl);
  return ext !== '' && BLOCKED_EXT_SET.has(ext);
}

export function isAllowedComicExtension(nameOrUrl) {
  const ext = extractFileExtension(nameOrUrl);
  return ext !== '' && ALLOWED_EXT_SET.has(ext);
}

export function isAllowedComicFile(nameOrUrl, mimeType = '') {
  const ext = extractFileExtension(nameOrUrl);
  if (ext && BLOCKED_EXT_SET.has(ext)) return false;
  if (ext) return ALLOWED_EXT_SET.has(ext);
  const cleanMime = String(mimeType || '').toLowerCase().split(';')[0].trim();
  if (!cleanMime || cleanMime === 'application/octet-stream') return false;
  return ALLOWED_MIME_SET.has(cleanMime);
}

export function detectMagicFormat(input) {
  const bytes = toUint8Array(input);
  if (!bytes || bytes.length < 4) return null;

  // ZIP: PK\x03\x04 (local header), PK\x05\x06 (empty EOCD), PK\x07\x08 (spanned)
  if (
    bytes[0] === 0x50 &&
    bytes[1] === 0x4b &&
    ((bytes[2] === 0x03 && bytes[3] === 0x04) ||
      (bytes[2] === 0x05 && bytes[3] === 0x06) ||
      (bytes[2] === 0x07 && bytes[3] === 0x08))
  ) {
    return 'zip';
  }

  // RAR: "Rar!\x1a\x07" (RAR4 / RAR5) or 4-byte "Rar!" prefix
  if (
    bytes[0] === 0x52 &&
    bytes[1] === 0x61 &&
    bytes[2] === 0x72 &&
    bytes[3] === 0x21
  ) {
    if (bytes.length >= 6 && (bytes[4] !== 0x1a || bytes[5] !== 0x07)) {
      return null;
    }
    return 'rar';
  }

  // PDF: "%PDF-"
  if (
    bytes.length >= 5 &&
    bytes[0] === 0x25 &&
    bytes[1] === 0x50 &&
    bytes[2] === 0x44 &&
    bytes[3] === 0x46 &&
    bytes[4] === 0x2d
  ) {
    return 'pdf';
  }

  return null;
}

export function validateMagicBytes(input, expectedExt = '') {
  const format = detectMagicFormat(input);
  if (!format) {
    return {
      valid: false,
      format: null,
      reason: 'File header does not match ZIP/CBZ, RAR/CBR, or PDF magic bytes.',
    };
  }

  const ext = String(expectedExt || '').toLowerCase().replace(/^\./, '').trim();
  if (ext) {
    const matches =
      ((ext === 'cbz' || ext === 'zip') && format === 'zip') ||
      (ext === 'cbr' && format === 'rar') ||
      (ext === 'pdf' && format === 'pdf');
    if (!matches) {
      return {
        valid: false,
        format,
        reason: `File magic bytes (${format}) do not match .${ext} extension.`,
      };
    }
  }

  return { valid: true, format, reason: null };
}

export function sanitizeFilename(filename, fallbackExt = '') {
  const raw = String(filename || '').replace(/\0/g, '').replace(/[\x00-\x1f\x7f]/g, '');
  const baseName = raw.replace(/\\/g, '/').split('/').pop() || '';
  const cleaned = baseName
    .replace(/[<>:"/\\|?*]+/g, '_')
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/^\.+|\.+$/g, '');

  const fallback = String(fallbackExt || '').toLowerCase().replace(/^\./, '').trim();
  const dotIdx = cleaned.lastIndexOf('.');
  let stem = dotIdx > 0 ? cleaned.slice(0, dotIdx) : cleaned;
  let ext = dotIdx > 0 ? cleaned.slice(dotIdx + 1).toLowerCase().replace(/[^a-z0-9]/g, '') : '';

  stem = stem.replace(/^\.+|\.+$/g, '').trim();
  if (!stem || stem === '.' || stem === '..' || WINDOWS_RESERVED_RE.test(stem)) {
    stem = 'comic';
  }
  if (stem.length > 180) {
    stem = stem.slice(0, 180).trim();
  }

  const finalExt = ext || (ALLOWED_EXT_SET.has(fallback) ? fallback : '');
  return finalExt ? `${stem}.${finalExt}` : stem;
}

export function validateComicFile({ name = '', mimeType = '', bytes = null } = {}) {
  const ext = extractFileExtension(name);
  const sanitizedName = sanitizeFilename(name);

  if (ext && BLOCKED_EXT_SET.has(ext)) {
    return {
      valid: false,
      ext,
      format: null,
      sanitizedName,
      reason: `Blocked file extension .${ext}. ${UNSUPPORTED_FILE_MESSAGE}`,
    };
  }

  if (!isAllowedComicFile(name, mimeType)) {
    return {
      valid: false,
      ext,
      format: null,
      sanitizedName,
      reason: UNSUPPORTED_FILE_MESSAGE,
    };
  }

  if (bytes != null) {
    const magic = validateMagicBytes(bytes, ext);
    if (!magic.valid) {
      return {
        valid: false,
        ext,
        format: magic.format,
        sanitizedName,
        reason: magic.reason,
      };
    }
    return {
      valid: true,
      ext: ext || (magic.format === 'zip' ? 'cbz' : magic.format === 'rar' ? 'cbr' : 'pdf'),
      format: magic.format,
      sanitizedName,
      reason: null,
    };
  }

  const inferredFormat =
    ext === 'cbz' || ext === 'zip' ? 'zip' :
    ext === 'cbr' ? 'rar' :
    ext === 'pdf' ? 'pdf' : null;

  return {
    valid: true,
    ext,
    format: inferredFormat,
    sanitizedName,
    reason: null,
  };
}

const api = {
  ALLOWED_COMIC_EXTENSIONS,
  BLOCKED_EXTENSIONS,
  ALLOWED_COMIC_MIMES,
  UNSUPPORTED_FILE_MESSAGE,
  extractFileExtension,
  isBlockedExtension,
  isAllowedComicExtension,
  isAllowedComicFile,
  detectMagicFormat,
  validateMagicBytes,
  sanitizeFilename,
  validateComicFile,
};

if (typeof globalThis !== 'undefined') {
  globalThis.PanelCore = Object.assign(globalThis.PanelCore || {}, api, { fileValidation: api });
}
