import React, { useEffect, useState } from 'react';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Save, CheckCircle2, AlertTriangle, Loader2, KeyRound } from 'lucide-react';
import { authAPI } from '@/services/api';

/**
 * Dashboard PIN: a 4–6 digit code that unlocks the live view on a shared
 * desk tablet without typing a password.
 *
 * The first PIN is chosen from this open password session. Changing an
 * existing one additionally asks for the current PIN — a tablet left
 * unlocked must not be able to re-key the owner out of their own account.
 * The backend stores only a BCrypt hash and rate-limits wrong attempts.
 */
export const PinCard: React.FC = () => {
  const [configured, setConfigured] = useState<boolean | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [status, setStatus] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);

  const [currentPin, setCurrentPin] = useState('');
  const [pin, setPin] = useState('');
  const [confirmPin, setConfirmPin] = useState('');

  useEffect(() => {
    authAPI
      .pinStatus()
      .then((res) => setConfigured(res.data.configured))
      .catch(() => setStatus({ kind: 'err', text: 'Could not check the PIN status.' }))
      .finally(() => setLoading(false));
  }, []);

  const digits = (v: string) => v.replace(/\D/g, '');

  const save = async () => {
    setSaving(true);
    setStatus(null);
    try {
      if (!/^\d{4,6}$/.test(pin)) {
        setStatus({ kind: 'err', text: 'PIN must be 4 to 6 digits.' });
        return;
      }
      if (pin !== confirmPin) {
        setStatus({ kind: 'err', text: 'The two PINs do not match.' });
        return;
      }
      await authAPI.setPin(pin, configured ? currentPin : undefined);
      setConfigured(true);
      setCurrentPin('');
      setPin('');
      setConfirmPin('');
      setStatus({
        kind: 'ok',
        text: 'PIN saved — use it on the login screen next time.',
      });
    } catch (err: any) {
      const data = err?.response?.data;
      setStatus({
        kind: 'err',
        // Validation failures come back as { messages: { field: text } },
        // business failures as { message }.
        text:
          data?.message ||
          (data?.messages && Object.values(data.messages)[0]) ||
          'Could not save the PIN.',
      });
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <Card>
        <CardContent className="flex items-center gap-2 p-6 text-coolgrey">
          <Loader2 className="h-4 w-4 animate-spin" /> Loading PIN settings…
        </CardContent>
      </Card>
    );
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2">
          <KeyRound className="h-4 w-4 text-electric" />
          Dashboard PIN
        </CardTitle>
        <CardDescription>
          {configured
            ? 'Change the code that unlocks the dashboard on this device.'
            : 'Choose a 4–6 digit code to unlock the dashboard without your password.'}
        </CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <p
          className={`flex items-center gap-2 rounded-md border p-3 text-sm ${
            configured
              ? 'border-electric/40 bg-electric/10 text-electric'
              : 'border-warning/40 bg-warning/10 text-warning'
          }`}
        >
          {configured ? (
            <>
              <CheckCircle2 className="h-4 w-4 shrink-0" /> PIN sign-in is on.
            </>
          ) : (
            <>
              <AlertTriangle className="h-4 w-4 shrink-0" /> No PIN yet — sign in with your
              password until you set one.
            </>
          )}
        </p>

        <div className="space-y-3">
          {configured && (
            <PinRow
              label="Current PIN"
              value={currentPin}
              onChange={(v) => setCurrentPin(digits(v))}
            />
          )}
          <PinRow label={configured ? 'New PIN' : 'PIN'} value={pin} onChange={(v) => setPin(digits(v))} />
          <PinRow label="Repeat PIN" value={confirmPin} onChange={(v) => setConfirmPin(digits(v))} />
        </div>

        {status && (
          <p
            className={`flex items-start gap-2 rounded-md border p-3 text-sm ${
              status.kind === 'ok'
                ? 'border-electric/40 bg-electric/10 text-electric'
                : 'border-warning/40 bg-warning/10 text-warning'
            }`}
          >
            {status.kind === 'ok' ? (
              <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
            ) : (
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
            )}
            {status.text}
          </p>
        )}

        <Button
          onClick={save}
          disabled={saving}
          className="h-12 w-full bg-electric text-charcoal hover:bg-electric/90"
        >
          {saving ? (
            <Loader2 className="mr-2 h-4 w-4 animate-spin" />
          ) : (
            <Save className="mr-2 h-4 w-4" />
          )}
          {configured ? 'Change PIN' : 'Set PIN'}
        </Button>
      </CardContent>
    </Card>
  );
};

interface PinRowProps {
  label: string;
  value: string;
  onChange: (value: string) => void;
}

const PinRow: React.FC<PinRowProps> = ({ label, value, onChange }) => (
  <div>
    <label className="text-sm font-medium text-foreground">{label}</label>
    <input
      type="password"
      inputMode="numeric"
      maxLength={6}
      value={value}
      placeholder="••••"
      onChange={(e) => onChange(e.target.value)}
      autoComplete="off"
      className="mt-1 h-12 w-full rounded-md border border-input bg-background px-3 tracking-[0.5em] text-base text-foreground placeholder:tracking-normal placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
    />
  </div>
);
