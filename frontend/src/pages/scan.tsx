import React, { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Camera,
  AlertTriangle,
  Printer,
  Download,
  Share2,
  Copy,
  Check,
  ExternalLink,
  RefreshCw,
  Loader2,
  ChevronDown,
  ChevronUp,
} from 'lucide-react';
import { useQrScanner } from '@/hooks/useQrScanner';
import { qrAPI } from '@/services/api';

/**
 * The owner's registration QR — the thing that gets printed and stuck on the
 * wall.
 *
 * This screen exists for one loop: the owner prints the code, a walk-in scans
 * it with their own camera, the join form opens, they fill it in, and the
 * request lands on Members → New joins for approval. So the code itself is the
 * hero of the page — full width, on white, with the raw URL underneath for
 * anyone who'd rather type it — and everything else (actions, instructions,
 * the camera verifier) is secondary.
 *
 * Printing opens a dedicated poster window rather than calling window.print()
 * on this page: the app shell around it would otherwise come out on the paper
 * too, and a poster with a bottom nav bar stapled to it is not going on a wall.
 */
export const ScanPage: React.FC = () => {
  const navigate = useNavigate();

  const [qrBlob, setQrBlob] = useState<Blob | null>(null);
  const [qrUrl, setQrUrl] = useState<string | null>(null);
  const [joinUrl, setJoinUrl] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [printing, setPrinting] = useState(false);
  const [verify, setVerify] = useState(false);
  const [manual, setManual] = useState(false);
  const [manualValue, setManualValue] = useState('');
  const [lastSeen, setLastSeen] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      // 900px: crisp on screen and still sharp when printed at poster size.
      const [image, info] = await Promise.all([qrAPI.getImage(900), qrAPI.getInfo()]);
      setQrBlob(image.data);
      setJoinUrl(info.data);
    } catch {
      setLoadError('Could not load your QR code. Check your connection and try again.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  // One object URL per blob, revoked when it is replaced or the page unmounts —
  // otherwise every refresh leaks a little memory the tab never gets back.
  useEffect(() => {
    if (!qrBlob) {
      setQrUrl(null);
      return;
    }
    const url = URL.createObjectURL(qrBlob);
    setQrUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [qrBlob]);

  const canShare =
    typeof navigator !== 'undefined' && typeof navigator.share === 'function';

  const download = () => {
    if (!qrUrl) return;
    const anchor = document.createElement('a');
    anchor.href = qrUrl;
    anchor.download = 'gym-registration-qr.png';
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
      // Clipboard is blocked outside a secure context. The URL is printed on
      // the card and selectable, so there is still a way to get at it.
      setCopied(false);
    }
  };

  const share = async () => {
    if (!joinUrl) return;
    try {
      // Prefer handing over the image itself — a WhatsApp caption with a
      // picture of the code is more useful than a bare link.
      if (qrUrl && typeof navigator.canShare === 'function') {
        const blob = await (await fetch(qrUrl)).blob();
        const file = new File([blob], 'gym-registration-qr.png', { type: 'image/png' });
        if (navigator.canShare({ files: [file] })) {
          await navigator.share({
            files: [file],
            title: 'Join our gym',
            text: 'Scan this to register:',
          });
          return;
        }
      }
      await navigator.share({ title: 'Join our gym', url: joinUrl });
    } catch {
      // Owner dismissed the share sheet — nothing to report.
    }
  };

  /**
   * Print a clean poster in its own window.
   *
   * Falls back to printing this page if the popup is blocked; the section
   * hides its own chrome in print, so the result is still usable even then.
   */
  const printPoster = async () => {
    if (!qrBlob || !joinUrl || printing) return;
    setPrinting(true);
    try {
      const dataUrl = await blobToDataUrl(qrBlob);
      const win = window.open('', '_blank');
      if (!win) throw new Error('popup-blocked');

      win.document.write(posterHtml(dataUrl, joinUrl));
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

  // ── Camera verifier ──────────────────────────────────────────────────────
  const handleDetect = useCallback(
    (text: string) => {
      setLastSeen(text);
      try {
        const url = new URL(text);
        if (url.origin === window.location.origin) {
          navigate(`${url.pathname}${url.search}`);
          return;
        }
      } catch {
        // Not a URL: fall through and show it verbatim.
      }
    },
    [navigate]
  );

  const { videoRef, state, error, start, stop } = useQrScanner({ onDetect: handleDetect });

  return (
    <div className="mx-auto w-full max-w-lg space-y-5 print:max-w-none print:bg-white print:text-black">
      {/* ── Heading ── */}
      <div className="print:hidden">
        <h2 className="text-xl font-bold text-foreground">Registration QR</h2>
      </div>

      {/* ── Loading ── */}
      {loading && (
        <div className="flex items-center gap-2 rounded-xl border border-edge bg-surface p-6 text-sm text-coolgrey print:hidden">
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
      {!loading && !loadError && qrUrl && joinUrl && (
        <div className="rounded-xl border border-edge bg-white p-6 text-center print:rounded-none print:border-2 print:border-black print:p-0 print:shadow-none">
          <img
            src={qrUrl}
            alt="QR code that opens your gym's join form"
            className="mx-auto block w-full max-w-[300px] print:max-w-[520px]"
          />
          <p className="mt-5 font-display text-2xl font-bold uppercase tracking-[0.2em] text-neutral-900 print:text-black">
            Scan to join
          </p>
          <p className="mt-4 break-all font-mono text-[11px] leading-relaxed text-neutral-900/70 print:text-black">
            {joinUrl}
          </p>
        </div>
      )}

      {/* ── Actions ── */}
      {!loading && !loadError && (
        <div className="space-y-3 print:hidden">
          <button
            onClick={printPoster}
            disabled={printing || !qrBlob}
            className="flex h-14 w-full items-center justify-center gap-2 rounded-md bg-electric text-base font-bold uppercase tracking-wide text-charcoal disabled:opacity-40"
          >
            {printing ? (
              <Loader2 className="h-5 w-5 animate-spin" />
            ) : (
              <Printer className="h-5 w-5" />
            )}
            Print poster
          </button>

          <div className="grid grid-cols-3 gap-3">
            <button
              onClick={download}
              disabled={!qrUrl}
              className="flex h-12 flex-col items-center justify-center gap-1 rounded-md border border-edge text-xs font-medium text-foreground disabled:opacity-40"
            >
              <Download className="h-4 w-4" />
              Download
            </button>

            {canShare && (
              <button
                onClick={share}
                disabled={!joinUrl}
                className="flex h-12 flex-col items-center justify-center gap-1 rounded-md border border-edge text-xs font-medium text-foreground disabled:opacity-40"
              >
                <Share2 className="h-4 w-4" />
                Share
              </button>
            )}

            <button
              onClick={copy}
              disabled={!joinUrl}
              className={`flex h-12 flex-col items-center justify-center gap-1 rounded-md border text-xs font-medium ${
                copied
                  ? 'border-electric text-electric'
                  : 'border-edge text-foreground disabled:opacity-40'
              }`}
            >
              {copied ? <Check className="h-4 w-4" /> : <Copy className="h-4 w-4" />}
              {copied ? 'Copied' : 'Copy link'}
            </button>
          </div>

          <a
            href={joinUrl ?? '#'}
            target="_blank"
            rel="noopener noreferrer"
            className="flex h-12 items-center justify-center gap-2 rounded-md border border-edge text-sm font-medium text-coolgrey"
          >
            Preview the form members see <ExternalLink className="h-4 w-4" />
          </a>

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

      {/* ── How it works ── */}
      <ol className="space-y-3 print:hidden">
        {[
          'Tap Print poster and stick it at the entrance or front desk.',
          'A member scans it with their phone camera — no app needed.',
          'They fill in their name, number and plan, then pay.',
          'You approve the request under Members → New joins.',
        ].map((step, i) => (
          <li key={i} className="flex gap-3 rounded-lg border border-edge bg-surface p-3.5">
            <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-electric text-xs font-bold text-charcoal">
              {i + 1}
            </span>
            <span className="text-sm leading-snug text-coolgrey">{step}</span>
          </li>
        ))}
      </ol>

      {/* ── Verify with a camera ── */}
      <div className="print:hidden">
        <button
          onClick={() => {
            setVerify((v) => !v);
            if (verify) {
              stop();
              setManual(false);
              setLastSeen(null);
            }
          }}
          className="flex h-12 w-full items-center justify-center gap-2 rounded-md border border-edge text-sm font-medium text-coolgrey"
          aria-expanded={verify}
        >
          <Camera className="h-4 w-4" />
          {verify ? 'Hide camera' : 'Check the code with a camera'}
          {verify ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
        </button>

        {verify && (
          <div className="mt-3 space-y-3">
            <p className="text-xs text-coolgrey">
              Point a phone at the printed code — this opens the same join form.
            </p>

            {state === 'running' && (
              <div className="relative overflow-hidden rounded-xl border border-edge bg-black">
                <video
                  ref={videoRef}
                  muted
                  playsInline
                  autoPlay
                  className="block aspect-square w-full object-cover"
                />
                <div className="pointer-events-none absolute inset-0">
                  <div className="absolute inset-8 rounded-xl border-2 border-electric/70 shadow-[inset_0_0_60px_rgba(198,255,0,0.12)]" />
                  <div className="absolute inset-x-0 top-1/2 h-0.5 animate-pulse bg-electric/60" />
                </div>
                <div className="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/80 to-transparent p-3 text-center text-xs text-neutral-50">
                  Align the code inside the frame
                </div>
              </div>
            )}

            {state !== 'running' && (
              <div className="rounded-xl border border-edge bg-surface p-4 text-center">
                <p className="text-sm text-coolgrey">
                  {error ||
                    (state === 'requesting'
                      ? 'Waiting for camera permission…'
                      : 'Camera is off. Turn it on to scan, or paste the link below.')}
                </p>
              </div>
            )}

            <div className="grid gap-3">
              {state !== 'running' ? (
                <button
                  onClick={start}
                  disabled={state === 'requesting'}
                  className="flex h-12 w-full items-center justify-center gap-2 rounded-md bg-electric text-sm font-bold uppercase tracking-wide text-charcoal disabled:opacity-40"
                >
                  <Camera className="h-4 w-4" />
                  {state === 'requesting' ? 'Starting…' : 'Turn on camera'}
                </button>
              ) : (
                <button
                  onClick={stop}
                  className="flex h-12 w-full items-center justify-center rounded-md border border-edge text-sm font-medium text-foreground"
                >
                  Turn off camera
                </button>
              )}

              <button
                onClick={() => setManual((m) => !m)}
                className="flex h-11 items-center justify-center gap-2 rounded-md border border-edge text-sm text-coolgrey"
              >
                Enter the link manually
              </button>
            </div>

            {manual && (
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  const value = manualValue.trim();
                  if (!value) return;
                  setLastSeen(value);
                  try {
                    const url = new URL(value);
                    if (url.origin === window.location.origin) {
                      navigate(`${url.pathname}${url.search}`);
                      return;
                    }
                  } catch {
                    // Show the raw value below instead of failing silently.
                  }
                }}
                className="space-y-3 rounded-xl border border-edge bg-surface p-4"
              >
                <label className="text-sm font-medium text-foreground">Registration link</label>
                <input
                  value={manualValue}
                  onChange={(e) => setManualValue(e.target.value)}
                  inputMode="url"
                  placeholder="https://…/register?gym=…"
                  className="h-12 w-full rounded-md border border-edge bg-background px-3 text-base text-foreground placeholder:text-coolgrey focus:border-electric focus:outline-none"
                />
                <button
                  type="submit"
                  className="flex h-12 w-full items-center justify-center gap-2 rounded-md bg-electric text-sm font-bold uppercase tracking-wide text-charcoal"
                >
                  Open <ExternalLink className="h-4 w-4" />
                </button>
              </form>
            )}

            {lastSeen && (
              <div className="rounded-lg border border-edge bg-surface p-4">
                <p className="text-xs uppercase tracking-wider text-coolgrey">Scanned value</p>
                <p className="mt-1 break-all font-mono text-sm text-foreground">{lastSeen}</p>
                <p className="mt-2 text-xs text-coolgrey">
                  Not a link to this app — nothing was opened.
                </p>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
};

/** FileReader as a promise — used to inline the QR into the print window. */
function blobToDataUrl(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}

/** Escape user-visible text before it goes into the generated poster HTML. */
function escapeHtml(value: string): string {
  return value.replace(
    /[&<>"']/g,
    (char) =>
      ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[char] ?? char
  );
}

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

/**
 * The poster. Deliberately its own document: white paper, one big code, the
 * URL in plain text for typists — and none of the dashboard's chrome.
 */
function posterHtml(dataUrl: string, joinUrl: string): string {
  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Scan to join</title>
<style>
  @page { margin: 14mm; }
  * { box-sizing: border-box; }
  html, body { margin: 0; padding: 0; background: #fff; color: #000; }
  body {
    font-family: system-ui, -apple-system, "Segoe UI", Roboto, Arial, sans-serif;
    display: flex; min-height: 100vh; align-items: center; justify-content: center;
  }
  .wrap { width: 100%; max-width: 560px; margin: 0 auto; text-align: center; padding: 24px 16px; }
  img { display: block; width: 100%; max-width: 460px; height: auto; margin: 0 auto; }
  h1 {
    font-size: 40px; line-height: 1.1; margin: 24px 0 8px;
    text-transform: uppercase; letter-spacing: 0.14em;
  }
  .sub { font-size: 17px; line-height: 1.5; margin: 0 0 18px; color: #333; }
  .url {
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    font-size: 13px; line-height: 1.6; word-break: break-all; margin: 0;
    padding: 12px; border: 1px dashed #999; border-radius: 8px;
  }
  .foot { margin-top: 16px; font-size: 12px; color: #666; letter-spacing: 0.04em; }
</style>
</head>
<body>
  <div class="wrap">
    <img src="${dataUrl}" alt="Registration QR code">
    <h1>Scan to join</h1>
    <p class="sub">Point your camera at the code, fill in the form and you're in.</p>
    <p class="url">${escapeHtml(joinUrl)}</p>
    <p class="foot">No app needed — any phone camera will do.</p>
  </div>
</body>
</html>`;
}

export default ScanPage;
