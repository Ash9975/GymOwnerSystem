import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  Check,
  Copy,
  Download,
  Loader2,
  Printer,
  RefreshCw,
} from 'lucide-react';
import { qrAPI } from '@/services/api';
import { useAuth } from '@/hooks/useAuth';
import { gymDisplayName } from '@/lib/gymName';
import { renderRegistrationQrPng } from '@/lib/registrationQr';

/**
 * "My Gym QR" — the code that goes on the wall.
 *
 * The owner never scans anything in this flow: members point their own phone
 * camera at this code, the public join form opens at /register?gym=<id>, and
 * the request lands on Members → New joins for approval. So the code is the
 * hero of the page — big, centred, on white — with the gym name and the raw
 * URL underneath for anyone who would rather type it, and three actions:
 * download the PNG, print it, copy the link. There is deliberately no camera
 * and no scanner here; the only camera involved belongs to the member.
 *
 * Printing opens a dedicated poster window instead of calling window.print()
 * on this page: the app shell would otherwise come out on the paper too, and
 * a poster with a bottom nav bar stapled to it is not going on a wall.
 */
export const ScanPage: React.FC = () => {
  const { user } = useAuth();
  const gymName = gymDisplayName(user?.name);

  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);
  const [joinUrl, setJoinUrl] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [printing, setPrinting] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      // The URL first: it is both the text under the code and the input the
      // code is generated from, so one fetch covers the whole page.
      const info = await qrAPI.getInfo();
      const url = String(info.data).trim();
      const dataUrl = await renderRegistrationQrPng(url);
      setJoinUrl(url);
      setQrDataUrl(dataUrl);
    } catch {
      setLoadError('Could not build your QR code. Check your connection and try again.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  /** Bytes handed to the browser when Download is pressed. */
  const download = () => {
    if (!qrDataUrl) return;
    const anchor = document.createElement('a');
    anchor.href = qrDataUrl;
    anchor.download = `${fileSlug(gymName)}-registration-qr.png`;
    document.body.appendChild(anchor);
    anchor.click();
    anchor.remove();
  };

  const copy = async () => {
    if (!joinUrl) return;
    try {
      await navigator.clipboard.writeText(joinUrl);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      // Clipboard is blocked outside a secure context. The URL is on the card
      // and selectable, so there is still a way to get at it.
      setCopied(false);
    }
  };

  /**
   * Print the poster in its own window: gym name, code, one line of copy —
   * and nothing else.
   *
   * Falls back to printing this page if the popup is blocked; the card hides
   * its own chrome in print, so the result is still usable even then.
   */
  const printPoster = async () => {
    if (!qrDataUrl || printing) return;
    setPrinting(true);
    try {
      const win = window.open('', '_blank');
      if (!win) throw new Error('popup-blocked');

      win.document.write(posterHtml(qrDataUrl, gymName));
      win.document.close();
      win.focus();

      // The image has to finish decoding before the dialog opens, or some
      // browsers hand back a blank sheet.
      await new Promise((resolve) => window.setTimeout(resolve, 400));
      win.print();
    } catch {
      window.print();
    } finally {
      setPrinting(false);
    }
  };

  return (
    <div className="mx-auto w-full max-w-lg space-y-5 print:max-w-none print:bg-white print:text-black">
      {/* ── Heading ── */}
      <div className="print:hidden">
        <h2 className="text-xl font-bold text-foreground">My Gym QR</h2>
      </div>

      {/* ── Loading ── */}
      {loading && (
        <div
          role="status"
          className="flex items-center gap-2 rounded-xl border border-edge bg-surface p-6 text-sm text-coolgrey print:hidden"
        >
          <Loader2 className="h-4 w-4 animate-spin" /> Building your QR code…
        </div>
      )}

      {/* ── Failure ── */}
      {!loading && loadError && (
        <div
          className="rounded-xl border border-destructive/40 bg-destructive/10 p-5 text-sm text-destructive print:hidden"
          role="alert"
        >
          <p className="flex items-start gap-2">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
            {loadError}
          </p>
          <button
            onClick={load}
            className="mt-3 flex h-11 items-center gap-2 rounded-md border border-edge px-4 text-sm font-medium text-foreground"
          >
            <RefreshCw className="h-4 w-4" /> Retry
          </button>
        </div>
      )}

      {/* ── The code itself ── */}
      {!loading && !loadError && qrDataUrl && joinUrl && (
        <div className="rounded-xl border border-edge bg-white p-6 text-center print:rounded-none print:border-2 print:border-black print:p-0 print:shadow-none">
          <p className="font-display text-lg font-bold uppercase tracking-[0.18em] text-neutral-900 print:text-black">
            {gymName}
          </p>
          <img
            src={qrDataUrl}
            alt={`QR code that opens ${gymName}'s join form`}
            className="mx-auto mt-4 block w-full max-w-[420px] print:max-w-[520px]"
          />
          <p className="mt-5 break-all font-mono text-[11px] leading-relaxed text-neutral-900/70 print:hidden">
            {joinUrl}
          </p>
        </div>
      )}

      {/* ── Actions ── */}
      {!loading && !loadError && (
        <div className="space-y-3 print:hidden">
          <button
            onClick={printPoster}
            disabled={printing || !qrDataUrl}
            className="flex h-14 w-full items-center justify-center gap-2 rounded-md bg-electric text-base font-bold uppercase tracking-wide text-charcoal disabled:opacity-40"
          >
            {printing ? (
              <Loader2 className="h-5 w-5 animate-spin" />
            ) : (
              <Printer className="h-5 w-5" />
            )}
            Print QR
          </button>

          <div className="grid grid-cols-2 gap-3">
            <button
              onClick={download}
              disabled={!qrDataUrl}
              className="flex h-12 items-center justify-center gap-2 rounded-md border border-edge text-sm font-medium text-foreground disabled:opacity-40"
            >
              <Download className="h-4 w-4" />
              Download QR (PNG)
            </button>

            <button
              onClick={copy}
              disabled={!joinUrl}
              className={`flex h-12 items-center justify-center gap-2 rounded-md border text-sm font-medium ${
                copied
                  ? 'border-electric text-electric'
                  : 'border-edge text-foreground disabled:opacity-40'
              }`}
            >
              {copied ? <Check className="h-4 w-4" /> : <Copy className="h-4 w-4" />}
              {copied ? 'Copied' : 'Copy registration link'}
            </button>
          </div>

          {isLocalhost(joinUrl) && (
            <p
              role="status"
              className="rounded-lg border border-warning/40 bg-warning/10 p-3.5 text-xs leading-relaxed text-warning"
            >
              This code points at <strong>localhost</strong>, so it only opens on this
              computer. Have your system administrator publish your public address
              before printing one for the wall.
            </p>
          )}
        </div>
      )}
    </div>
  );
};

/**
 * True when the encoded URL can only ever resolve on this machine. Worth
 * saying out loud, because the whole point of the screen is to print something
 * a stranger's phone has to be able to open.
 */
function isLocalhost(url: string | null): boolean {
  if (!url) return false;
  try {
    const host = new URL(url).hostname.replace(/^\[|\]$/g, '');
    return host === 'localhost' || host === '127.0.0.1' || host === '::1';
  } catch {
    // Not a URL at all — leave it alone rather than guessing.
    return false;
  }
}

/** Gym name → a safe PNG filename. */
function fileSlug(name: string): string {
  return (
    name
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '-')
      .replace(/^-+|-+$/g, '') || 'gym'
  );
}

/**
 * The poster. Deliberately its own document: white paper, the gym name, one
 * big code, one line of copy — and none of the dashboard's chrome.
 */
function posterHtml(dataUrl: string, gymName: string): string {
  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escapeHtml(gymName)} — Scan to join</title>
<style>
  @page { margin: 14mm; }
  * { box-sizing: border-box; }
  html, body { margin: 0; padding: 0; background: #fff; color: #000; }
  body {
    font-family: system-ui, -apple-system, "Segoe UI", Roboto, Arial, sans-serif;
    display: flex; min-height: 100vh; align-items: center; justify-content: center;
  }
  .wrap { width: 100%; max-width: 560px; margin: 0 auto; text-align: center; padding: 24px 16px; }
  h1 {
    font-size: 38px; line-height: 1.1; margin: 0 0 24px;
    text-transform: uppercase; letter-spacing: 0.14em;
  }
  img { display: block; width: 100%; max-width: 460px; height: auto; margin: 0 auto; }
  .tag {
    font-size: 24px; line-height: 1.4; margin: 26px 0 0; font-weight: 600;
    letter-spacing: 0.04em;
  }
</style>
</head>
<body>
  <div class="wrap">
    <h1>${escapeHtml(gymName)}</h1>
    <img src="${dataUrl}" alt="Registration QR code">
    <p class="tag">Scan to join / renew your membership</p>
  </div>
</body>
</html>`;
}

/** Escape user-visible text before it goes into the generated poster HTML. */
function escapeHtml(value: string): string {
  return value.replace(
    /[&<>"']/g,
    (char) =>
      ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[char] ?? char
  );
}

export default ScanPage;
