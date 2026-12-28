import QRCode from 'qrcode';

/**
 * Size the QR is rendered at before it is displayed or downloaded.
 *
 * 1024px keeps the modules crisp when the PNG is blown up on a poster and
 * when a phone camera decides to focus on a screen rather than paper. The
 * file stays small because a QR is two flat colours.
 */
export const QR_PNG_SIZE = 1024;

/**
 * Render the registration URL to a PNG data URL, right here in the browser.
 *
 * The page generates the code itself rather than asking the backend for an
 * image: the URL is already fetched from GET /api/qr/info, so a second round
 * trip (and a second thing to keep in sync) buys nothing. `qrcode` draws onto
 * an offscreen canvas, which is also where the Download button gets its bytes.
 *
 * 'H' error correction: a poster gets taped over, scuffed and photographed at
 * an angle, and at this size the redundancy costs almost nothing in density.
 */
export async function renderRegistrationQrPng(
  url: string,
  size: number = QR_PNG_SIZE
): Promise<string> {
  return QRCode.toDataURL(url, {
    width: size,
    margin: 2,
    errorCorrectionLevel: 'H',
    color: { dark: '#000000', light: '#ffffff' },
  });
}
