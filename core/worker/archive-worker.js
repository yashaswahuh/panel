import { extractZipArchive } from '../archive.js';
import { detectMagicFormat } from '../file-validation.js';

function normalizeToArrayBuffer(input) {
  if (input instanceof ArrayBuffer) return input;
  if (ArrayBuffer.isView(input)) {
    if (input.byteOffset === 0 && input.byteLength === input.buffer.byteLength) {
      return input.buffer;
    }
    return input.buffer.slice(input.byteOffset, input.byteOffset + input.byteLength);
  }
  return null;
}

function pageBytesToBuffer(bytes) {
  if (bytes instanceof ArrayBuffer) return bytes;
  if (ArrayBuffer.isView(bytes)) {
    if (bytes.byteOffset === 0 && bytes.byteLength === bytes.buffer.byteLength) {
      return bytes.buffer;
    }
    return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
  }
  return new ArrayBuffer(0);
}

async function handleExtractRequest(payload) {
  const { id = null, buffer, fileName = '' } = payload || {};
  const ab = normalizeToArrayBuffer(buffer);
  if (!ab || ab.byteLength < 4) {
    return {
      response: {
        id,
        ok: false,
        code: 'INVALID_INPUT',
        error: 'Empty or unreadable comic archive.',
      },
      transferables: [],
    };
  }

  const head = new Uint8Array(ab, 0, Math.min(16, ab.byteLength));
  const magic = detectMagicFormat(head);

  if (magic === 'rar' || /\.cbr$/i.test(fileName)) {
    return {
      response: {
        id,
        ok: false,
        code: 'UNSUPPORTED_RAR',
        error: 'CBR (RAR) archives require native desktop decoding or conversion to .cbz, .zip, or .pdf.',
      },
      transferables: [],
    };
  }

  if (magic === 'pdf' || /\.pdf$/i.test(fileName)) {
    return {
      response: {
        id,
        ok: false,
        code: 'PDF_NOT_ARCHIVE',
        error: 'PDF files open directly in the PDF viewer.',
      },
      transferables: [],
    };
  }

  if (magic !== 'zip') {
    return {
      response: {
        id,
        ok: false,
        code: 'CORRUPT_ARCHIVE',
        error: 'Invalid or corrupted CBZ/ZIP archive (missing ZIP signature).',
      },
      transferables: [],
    };
  }

  const extracted = await extractZipArchive(ab);
  const transferSet = new Set();
  const pages = extracted.pages.map((p) => {
    const pageBuf = pageBytesToBuffer(p.bytes);
    transferSet.add(pageBuf);
    return {
      name: p.name,
      mime: p.mimeType,
      buffer: pageBuf,
    };
  });

  return {
    response: {
      id,
      ok: true,
      pages,
      comicInfo: extracted.comicInfo || null,
      totalPages: pages.length,
    },
    transferables: Array.from(transferSet),
  };
}

if (typeof self !== 'undefined' && typeof self.addEventListener === 'function') {
  self.addEventListener('message', async (event) => {
    const data = event?.data || {};
    const id = data.id ?? null;
    try {
      const { response, transferables } = await handleExtractRequest(data);
      self.postMessage(response, transferables);
    } catch (err) {
      self.postMessage({
        id,
        ok: false,
        code: 'EXTRACT_ERROR',
        error: err?.message || 'Could not extract comic archive.',
      });
    }
  });
}

export { handleExtractRequest };
