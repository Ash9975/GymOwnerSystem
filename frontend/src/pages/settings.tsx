import React, { useEffect, useState } from 'react';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import {
  Save,
  MessageCircle,
  CheckCircle2,
  AlertTriangle,
  Loader2,
  ExternalLink,
  ShieldCheck,
} from 'lucide-react';
import api from '@/services/api';
import { RazorpayCard } from '@/components/settings/razorpay-card';
import { PinCard } from '@/components/settings/pin-card';

interface ProviderInfo {
  id: string;
  name: string;
  description: string;
}

interface WhatsAppSettings {
  selected: string;
  configured: boolean;
  providers: ProviderInfo[];
  metaAccessToken: string;
  metaPhoneNumberId: string;
  metaBusinessAccountId: string;
  twilioAccountSid: string;
  twilioAuthToken: string;
  twilioFromNumber: string;
}

interface TestResult {
  success: boolean;
  message: string;
  link?: string;
}

/**
 * Settings screen. The WhatsApp card is the live one — it reads the owner's
 * stored driver, lets them switch, and sends a test to their own phone so a
 * broken credential shows up here instead of on a member's renewal notice.
 */
export const SettingsPage: React.FC = () => {
  const [settings, setSettings] = useState<WhatsAppSettings | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [testing, setTesting] = useState(false);
  const [status, setStatus] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const [test, setTest] = useState<TestResult | null>(null);

  // Credential fields. Blank means "leave as stored", which is how we avoid
  // writing the masked placeholder back over a real token.
  const [form, setForm] = useState({
    provider: 'WALINK',
    metaAccessToken: '',
    metaPhoneNumberId: '',
    metaBusinessAccountId: '',
    twilioAccountSid: '',
    twilioAuthToken: '',
    twilioFromNumber: '',
  });

  useEffect(() => {
    api
      .get<WhatsAppSettings>('/settings/whatsapp')
      .then((res) => {
        setSettings(res.data);
        setForm((f) => ({
          ...f,
          provider: res.data.selected || 'WALINK',
          // Only seed editable fields that aren't secret-masked.
          metaPhoneNumberId: res.data.metaPhoneNumberId || '',
          metaBusinessAccountId: res.data.metaBusinessAccountId || '',
          twilioFromNumber: res.data.twilioFromNumber || '',
        }));
      })
      .catch(() =>
        setStatus({ kind: 'err', text: 'Could not load WhatsApp settings.' })
      )
      .finally(() => setLoading(false));
  }, []);

  const save = async () => {
    setSaving(true);
    setStatus(null);
    setTest(null);
    try {
      const res = await api.put<{ configured: boolean; message: string }>(
        '/settings/whatsapp',
        form
      );
      setStatus({
        kind: res.data.configured ? 'ok' : 'err',
        text: res.data.message,
      });
      const refreshed = await api.get<WhatsAppSettings>('/settings/whatsapp');
      setSettings(refreshed.data);
    } catch (err: any) {
      setStatus({
        kind: 'err',
        text:
          err?.response?.data?.message ||
          err?.response?.data?.messages?.provider ||
          'Could not save settings.',
      });
    } finally {
      setSaving(false);
    }
  };

  const sendTest = async () => {
    setTesting(true);
    setTest(null);
    setStatus(null);
    try {
      const res = await api.post<TestResult>('/settings/whatsapp/test');
      setTest(res.data);
    } catch (err: any) {
      setTest({
        success: false,
        message: err?.response?.data?.message || 'Test failed.',
      });
    } finally {
      setTesting(false);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center gap-2 text-coolgrey">
        <Loader2 className="h-4 w-4 animate-spin" /> Loading settings…
      </div>
    );
  }

  return (
    <div className="space-y-5">
      <h2 className="text-xl font-bold text-foreground">Settings</h2>

      {/* ── WhatsApp delivery ── */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2">
            <MessageCircle className="h-4 w-4 text-electric" />
            WhatsApp delivery
          </CardTitle>
          <CardDescription>Join, expiry and payment messages.</CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          {/* Provider switch — radio cards, one thumb-tap each */}
          <fieldset>
            <legend className="mb-2 text-sm font-medium text-foreground">Provider</legend>
            <div className="space-y-3">
              {(settings?.providers ?? []).map((p) => {
                const active = p.id === form.provider;
                return (
                  <label
                    key={p.id}
                    className={`flex cursor-pointer items-start gap-3 rounded-lg border p-4 transition-colors ${
                      active
                        ? 'border-electric bg-electric/10'
                        : 'border-edge bg-surface active:bg-foreground/5'
                    }`}
                  >
                    <input
                      type="radio"
                      name="whatsapp-provider"
                      value={p.id}
                      checked={active}
                      onChange={() => {
                        setForm((f) => ({ ...f, provider: p.id }));
                        setStatus(null);
                        setTest(null);
                      }}
                      className="mt-1 h-5 w-5 shrink-0 accent-electric"
                    />
                    <span className="min-w-0 flex-1">
                      <span className="block text-sm font-medium text-foreground">{p.name}</span>
                      <span className="mt-0.5 block text-xs leading-relaxed text-coolgrey">
                        {p.description}
                      </span>
                    </span>
                    {active && settings?.configured && (
                      <CheckCircle2 className="h-5 w-5 shrink-0 text-electric" />
                    )}
                  </label>
                );
              })}
            </div>
          </fieldset>

          {/* ── Meta credentials ── */}
          {form.provider === 'META' && (
            <div className="space-y-3 rounded-lg border border-edge bg-surface p-4">
              <p className="text-xs font-medium uppercase tracking-wider text-coolgrey">
                Meta credentials
              </p>
              <InputRow
                label="Access token"
                hint="Leave blank to keep the saved token"
                type="password"
                value={form.metaAccessToken}
                placeholder={settings?.metaAccessToken ? '•••••••• (saved)' : 'Paste your access token'}
                onChange={(v) => setForm((f) => ({ ...f, metaAccessToken: v }))}
              />
              <InputRow
                label="Phone number ID"
                value={form.metaPhoneNumberId}
                placeholder="e.g. 109384756219830"
                onChange={(v) => setForm((f) => ({ ...f, metaPhoneNumberId: v }))}
              />
              <InputRow
                label="Business account ID"
                value={form.metaBusinessAccountId}
                placeholder="e.g. 123456789012345"
                onChange={(v) => setForm((f) => ({ ...f, metaBusinessAccountId: v }))}
              />
            </div>
          )}

          {/* ── Twilio credentials ── */}
          {form.provider === 'TWILIO' && (
            <div className="space-y-3 rounded-lg border border-edge bg-surface p-4">
              <p className="text-xs font-medium uppercase tracking-wider text-coolgrey">
                Twilio credentials
              </p>
              <InputRow
                label="Account SID"
                hint="Leave blank to keep the saved SID"
                value={form.twilioAccountSid}
                placeholder={settings?.twilioAccountSid ? '•••••••• (saved)' : 'AC…'}
                onChange={(v) => setForm((f) => ({ ...f, twilioAccountSid: v }))}
              />
              <InputRow
                label="Auth token"
                type="password"
                hint="Leave blank to keep the saved token"
                value={form.twilioAuthToken}
                placeholder={settings?.twilioAuthToken ? '•••••••• (saved)' : 'Paste your auth token'}
                onChange={(v) => setForm((f) => ({ ...f, twilioAuthToken: v }))}
              />
              <InputRow
                label="Sender number"
                value={form.twilioFromNumber}
                placeholder="+14155550123 or whatsapp:+14155550123"
                onChange={(v) => setForm((f) => ({ ...f, twilioFromNumber: v }))}
              />
            </div>
          )}

          {/* ── Deep link note ── */}
          {form.provider === 'WALINK' && (
            <div className="rounded-lg border border-edge bg-surface p-4 text-xs leading-relaxed text-coolgrey">
              No credentials needed — each message opens WhatsApp with the text
              pre-filled, and you tap send.
            </div>
          )}

          {/* Status */}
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

          {/* Test result */}
          {test && (
            <div
              className={`rounded-md border p-3 text-sm ${
                test.success
                  ? 'border-electric/40 bg-electric/10 text-foreground'
                  : 'border-destructive/40 bg-destructive/10 text-destructive'
              }`}
            >
              <p>{test.message}</p>
              {test.success && test.link && (
                <a
                  href={test.link}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="mt-2 inline-flex h-11 items-center gap-2 rounded-md bg-electric px-4 text-sm font-bold text-charcoal"
                >
                  Open WhatsApp <ExternalLink className="h-4 w-4" />
                </a>
              )}
            </div>
          )}

          <div className="flex flex-col gap-3 sm:flex-row">
            <Button
              onClick={save}
              disabled={saving}
              className="h-12 flex-1 bg-electric text-charcoal hover:bg-electric/90"
            >
              {saving ? (
                <Loader2 className="mr-2 h-4 w-4 animate-spin" />
              ) : (
                <Save className="mr-2 h-4 w-4" />
              )}
              Save
            </Button>
            <Button
              onClick={sendTest}
              disabled={testing || saving}
              variant="outline"
              className="h-12 flex-1 border-edge"
            >
              {testing ? (
                <Loader2 className="mr-2 h-4 w-4 animate-spin" />
              ) : (
                <MessageCircle className="mr-2 h-4 w-4" />
              )}
              Send test to my phone
            </Button>
          </div>

          <p className="flex items-start gap-1.5 text-xs text-coolgrey">
            <ShieldCheck className="mt-0.5 h-3.5 w-3.5 shrink-0" />
            Secrets are stored per gym and never shown back in full.
          </p>
        </CardContent>
      </Card>

      {/* ── Online payments ── */}
      <RazorpayCard />

      {/* ── Quick dashboard unlock ── */}
      <PinCard />
    </div>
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

const InputRow: React.FC<InputRowProps> = ({
  label,
  hint,
  value,
  placeholder,
  type = 'text',
  onChange,
}) => (
  <div>
    <label className="text-sm font-medium text-foreground">{label}</label>
    <Input
      type={type}
      value={value}
      placeholder={placeholder}
      onChange={(e) => onChange(e.target.value)}
      className="mt-1"
      autoComplete="off"
    />
    {hint && <p className="mt-1 text-xs text-coolgrey">{hint}</p>}
  </div>
);

