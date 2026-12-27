import { useCallback, useEffect, useRef, useState } from 'react';
import jsQR from 'jsqr';

export type ScanState = 'idle' | 'requesting' | 'running' | 'denied' | 'unsupported';

interface UseQrScannerOptions {
  /** Called once per successful decode. Scanning stops on the first hit. */
  onDetect: (text: string) => void;
}

/**
 * Camera QR scanning on top of getUserMedia + jsQR.
 *
 * Why jsQR rather than the native BarcodeDetector API: BarcodeDetector ships in
 * Chrome/Android but not in iOS Safari, so an iPhone owner would get a dead
 * scanner. jsQR decodes on the main thread from canvas pixels, which works
 * everywhere a camera does. We throttle to ~8fps — full-rate 1080p decode is a
 * guaranteed way to cook a phone battery for no benefit.
 */
export function useQrScanner({ onDetect }: UseQrScannerOptions) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const rafRef = useRef<number | null>(null);
  const lastTickRef = useRef(0);
  const detectedRef = useRef(false);
  const onDetectRef = useRef(onDetect);

  // Keep the callback in a ref so a parent re-render doesn't restart the camera.
  useEffect(() => {
    onDetectRef.current = onDetect;
  }, [onDetect]);

  const [state, setState] = useState<ScanState>('idle');
  const [error, setError] = useState<string | null>(null);

  const stop = useCallback(() => {
    if (rafRef.current !== null) {
      cancelAnimationFrame(rafRef.current);
      rafRef.current = null;
    }
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
    if (videoRef.current) videoRef.current.srcObject = null;
    setState('idle');
  }, []);

  const tick = useCallback(
    (now: number) => {
      rafRef.current = requestAnimationFrame(tick);

      // ~8fps: enough for a steady scanner, cheap enough to not drain battery.
      if (now - lastTickRef.current < 125) return;
      lastTickRef.current = now;

      const video = videoRef.current;
      const canvas = canvasRef.current;
      if (!video || !canvas || video.readyState !== video.HAVE_ENOUGH_DATA) return;

      const width = video.videoWidth;
      const height = video.videoHeight;
      if (!width || !height) return;

      // Decode at a fixed max width; scaling down first roughly halves decode
      // cost with no visible loss on a code that fills the frame.
      const scale = Math.min(1, 640 / width);
      const w = Math.round(width * scale);
      const h = Math.round(height * scale);

      canvas.width = w;
      canvas.height = h;

      const ctx = canvas.getContext('2d', { willReadFrequently: true });
      if (!ctx) return;
      ctx.drawImage(video, 0, 0, w, h);

      const image = ctx.getImageData(0, 0, w, h);
      const code = jsQR(image.data, w, h, { inversionAttempts: 'dontInvert' });

      if (code?.data && !detectedRef.current) {
        detectedRef.current = true;
        onDetectRef.current(code.data);
        stop();
      }
    },
    [stop]
  );

  const start = useCallback(async () => {
    // No camera API at all (desktop without one, or an insecure origin).
    if (!navigator.mediaDevices?.getUserMedia) {
      setState('unsupported');
      setError('This browser cannot access a camera. Enter the details manually instead.');
      return;
    }

    setState('requesting');
    setError(null);
    detectedRef.current = false;

    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          // Rear camera first: the code is in front of you, not in your pocket.
          facingMode: { ideal: 'environment' },
          width: { ideal: 1280 },
          height: { ideal: 720 },
        },
        audio: false,
      });

      streamRef.current = stream;
      const video = videoRef.current;
      if (!video) {
        stop();
        return;
      }

      video.srcObject = stream;
      // Playsinline keeps iOS Safari from hijacking the element into fullscreen.
      video.setAttribute('playsinline', 'true');
      await video.play();

      setState('running');
      lastTickRef.current = 0;
      rafRef.current = requestAnimationFrame(tick);
    } catch (err: any) {
      const name = err?.name;
      if (name === 'NotAllowedError' || name === 'PermissionDeniedError') {
        setState('denied');
        setError('Camera access was blocked. Allow it in your browser settings to scan.');
      } else if (name === 'NotFoundError' || name === 'OverconstrainedError') {
        setState('unsupported');
        setError('No camera found on this device.');
      } else {
        setState('unsupported');
        setError('Could not start the camera. Enter the details manually instead.');
      }
    }
  }, [stop, tick]);

  // Always release the camera on unmount — a leaked torch keeps the LED on.
  useEffect(() => stop, [stop]);

  return { videoRef, state, error, start, stop };
}
