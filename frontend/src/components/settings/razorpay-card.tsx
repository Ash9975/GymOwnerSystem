import React, { useEffect, useState } from 'react';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Save, CheckCircle2, AlertTriangle, Loader2, CreditCard } from 'lucide-react';
import api from '@/services/api';

interface RazorpaySettings {
  keyId: string;
  keySecret: string;
  webhookSecret: string;
  configured: boolean;
}

/**
 * Razorpay keys for the join form's "Pay online" option.
 *
 * Read once on mount so the three inputs can show what is already stored
 * (masked — a key displayed once is a key in a screenshot). Blank means "leave
 * it alone", which is why a masked echo must never be written back as-is.
 */
export const RazorpayCard: React.FC = () => {
  const [settings, setSettings] = useState<RazorpaySettings | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [status, setStatus] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);

  const [form, setForm] = useState({
    keyId: '',
    keySecret: '',
    webhookSecret: '',
  });

  useEffect(() => {
    api
      .get<RazorpaySettings>('/settings/razorpay')
      .then((res) => setSettings(res.data))
      .catch(() => setStatus({ kind: 'err', text: 'Could not load the Razorpay settings.' }))
      .finally(() => setLoading(false));
  }, []);

  const save = async () => {
    setSaving(true);
    setStatus(null);
    try {
      const res = await api.put<{ configured: boolean; message: string }>(
        '/settings/razorpay',
        form
      );
      setStatus({ kind: res.data.configured ? 'ok' : 'err', text: res.data.message });
      const refreshed = await api.get<RazorpaySettings>('/settings/razorpay');
      setSettings(refreshed.data);
      setForm({ keyId: '', keySecret: '', webhookSecret: '' });
    } catch (err: any) {
      setStatus({
        kind: 'err',
        text: err?.response?.data?.message || 'Could not save the Razorpay settings.',
      });
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <Card>
        <CardContent className="flex items-center gap-2 p-6 text-coolgrey">
          <Loader2 className="h-4 w-4 animate-spin" /> Loading payment settings…
        </CardContent>
      </Card>
    );
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2">
          <CreditCard className="h-4 w-4 text-electric" />
          Online payments
        </CardTitle>
        <CardDescription>
          Lets members pick “Pay online” on the join form. Paste the keys from your Razorpay
          dashboard — settings.razorpay.com → Settings → API Keys.
        </CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <p
          className={`flex items-center gap-2 rounded-md border p-3 text-sm ${
            settings?.configured
              ? 'border-electric/40 bg-electric/10 text-electric'
              : 'border-warning/40 bg-warning/10 text-warning'
          }`}
        >
          {settings?.configured ? (
            <>
              <CheckCircle2 className="h-4 w-4 shrink-0" /> Online payments are live.
            </>
          ) : (
            <>
              <AlertTriangle className="h-4 w-4 shrink-0" /> Not configured yet — the join form
              currently offers “Pay at gym” only.
            </>
          )}
        </p>

        <div className="space-y-3">
          <InputRow
            label="Key ID"
            hint="Public identifier, starts with rzp_"
            value={form.keyId}
            placeholder={settings?.keyId ? settings.keyId : 'rzp_test_…'}
            onChange={(v) => setForm((f) => ({ ...f, keyId: v }))}
          />
          <InputRow
            label="Key Secret"
            hint="Leave blank to keep the saved secret"
            type="password"
            value={form.keySecret}
            placeholder={settings?.keySecret ? settings.keySecret : 'Paste your key secret'}
            onChange={(v) => setForm((f) => ({ ...f, keySecret: v }))}
          />
          <InputRow
            label="Webhook Secret"
            hint="Optional — used to verify Razorpay's webhook calls"
            type="password"
            value={form.webhookSecret}
            placeholder={settings?.webhookSecret ? settings.webhookSecret : 'Paste your webhook secret'}
            onChange={(v) => setForm((f) => ({ ...f, webhookSecret: v }))}
          />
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
          Save payment settings
        </Button>
      </CardContent>
    </Card>
  );
};

interface InputRowProps {
  label: string;
  hint?: string;
  value: string;
  placeholder?: string;
  type?: string;
  onChange: (value: string) => void;
}

const InputRow: React.FC<InputRowProps> = ({ label, hint, value, placeholder, type = 'text', onChange }) => (
  <div>
    <label className="text-sm font-medium text-foreground">{label}</label>
    <input
      type={type}
      value={value}
      placeholder={placeholder}
      onChange={(e) => onChange(e.target.value)}
      autoComplete="off"
      className="mt-1 h-12 w-full rounded-md border border-input bg-background px-3 text-base text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
    />
    {hint && <p className="mt-1 text-xs text-coolgrey">{hint}</p>}
  </div>
);
