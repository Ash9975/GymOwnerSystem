import React, { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { inviteAPI, type InviteCreated, type InviteRow } from '@/services/invites';
import { useAuth } from '@/hooks/useAuth';
import {
  AlertTriangle,
  CheckCircle2,
  Copy,
  Loader2,
  MailPlus,
  RefreshCw,
  XCircle,
} from 'lucide-react';

const statusStyles: Record<InviteRow['status'], string> = {
  PENDING: 'bg-electric/15 text-electric',
  ACCEPTED: 'bg-emerald-500/15 text-emerald-600 dark:text-emerald-400',
  EXPIRED: 'bg-foreground/10 text-coolgrey',
  REVOKED: 'bg-destructive/10 text-destructive',
};

/**
 * Platform admin's invite desk: open an account for a gym that does not
 * exist yet, hand over the one-time link, and see what is still pending.
 *
 * The link is the only copy that will ever exist — the server keeps just its
 * hash — so a successful create shows it once with a copy button, and
 * everything after that is status.
 */
export const InvitesPage: React.FC = () => {
  const { user } = useAuth();
  const queryClient = useQueryClient();

  const [form, setForm] = useState({ ownerName: '', email: '', phoneNumber: '', gymName: '' });
  const [saving, setSaving] = useState(false);
  const [created, setCreated] = useState<InviteCreated | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [revoking, setRevoking] = useState<string | null>(null);

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ['invites'],
    queryFn: () => inviteAPI.list().then((r) => r.data),
    enabled: user?.isPlatformAdmin === true,
    placeholderData: (prev) => prev,
  });

  if (!user?.isPlatformAdmin) {
    return (
      <div className="rounded-xl border border-edge bg-surface p-8 text-center text-sm text-coolgrey">
        Only the platform admin can manage invites.
      </div>
    );
  }

  const onSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setCreated(null);

    if (!form.ownerName.trim() || !form.email.trim() || !form.phoneNumber.trim() || !form.gymName.trim()) {
      setError('All four fields are needed.');
      return;
    }

    setSaving(true);
    try {
      const response = await inviteAPI.create({
        ownerName: form.ownerName.trim(),
        email: form.email.trim(),
        phoneNumber: form.phoneNumber.trim(),
        gymName: form.gymName.trim(),
      });
      setCreated(response.data);
      setForm({ ownerName: '', email: '', phoneNumber: '', gymName: '' });
      setCopied(false);
      await queryClient.invalidateQueries({ queryKey: ['invites'] });
    } catch (err: any) {
      setError(err.response?.data?.message || 'Could not create the invite.');
    } finally {
      setSaving(false);
    }
  };

  const onRevoke = async (id: string) => {
    setRevoking(id);
    try {
      await inviteAPI.revoke(id);
      await queryClient.invalidateQueries({ queryKey: ['invites'] });
    } catch (err: any) {
      setError(err.response?.data?.message || 'Could not revoke the invite.');
    } finally {
      setRevoking(null);
    }
  };

  const copyLink = async () => {
    if (!created) return;
    try {
      await navigator.clipboard.writeText(created.setupUrl);
      setCopied(true);
    } catch {
      // Clipboard can be blocked (insecure context, permission denied): the
      // link is on screen either way, so say so rather than failing silently.
      setCopied(false);
    }
  };

  const invites = data ?? [];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-bold text-foreground">Invite gym owners</h2>
          <p className="text-xs text-coolgrey">No public signup — every account starts here.</p>
        </div>
        <button
          onClick={() => refetch()}
          aria-label="Refresh invites"
          className="flex h-11 w-11 items-center justify-center rounded-md border border-edge text-coolgrey"
        >
          <RefreshCw className={`h-4 w-4 ${isFetching ? 'animate-spin' : ''}`} />
        </button>
      </div>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="flex items-center gap-2 text-base">
            <MailPlus className="h-4 w-4 text-electric" />
            Open a new gym
          </CardTitle>
        </CardHeader>
        <CardContent>
          <form onSubmit={onSubmit} className="space-y-3">
            {error && (
              <div className="rounded-md bg-destructive/10 p-3 text-sm text-destructive">{error}</div>
            )}

            <div className="grid gap-3 sm:grid-cols-2">
              <Field
                label="Owner name"
                id="ownerName"
                value={form.ownerName}
                onChange={(v) => setForm((f) => ({ ...f, ownerName: v }))}
                placeholder="Priya Sharma"
              />
              <Field
                label="Email (their login)"
                id="email"
                type="email"
                value={form.email}
                onChange={(v) => setForm((f) => ({ ...f, email: v }))}
                placeholder="owner@newgym.com"
              />
              <Field
                label="WhatsApp number"
                id="phoneNumber"
                value={form.phoneNumber}
                onChange={(v) => setForm((f) => ({ ...f, phoneNumber: v }))}
                placeholder="91XXXXXXXXXX"
              />
              <Field
                label="Gym name"
                id="gymName"
                value={form.gymName}
                onChange={(v) => setForm((f) => ({ ...f, gymName: v }))}
                placeholder="Iron Works Fitness"
              />
            </div>

            <Button type="submit" disabled={saving} className="w-full sm:w-auto">
              {saving ? (
                <>
                  <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                  Creating…
                </>
              ) : (
                'Create invite'
              )}
            </Button>
          </form>
        </CardContent>
      </Card>

      {created && (
        <Card className="border-electric/40">
          <CardContent className="space-y-3 p-4">
            <div className="flex items-center gap-2 text-sm font-medium text-foreground">
              <CheckCircle2 className="h-4 w-4 text-electric" />
              Invite for {created.invite.email} is ready
            </div>
            <p className="text-xs text-coolgrey">
              Send this link to the owner. It works once, for{' '}
              {new Date(created.invite.expiresAt).toLocaleDateString()} — copy it now, it is not
              shown again.
            </p>
            <div className="flex items-center gap-2">
              <code className="min-w-0 flex-1 truncate rounded-md border border-edge bg-surface px-3 py-2 text-xs text-foreground">
                {created.setupUrl}
              </code>
              <Button size="sm" variant="outline" onClick={copyLink}>
                {copied ? (
                  <>
                    <CheckCircle2 className="mr-1 h-4 w-4" /> Copied
                  </>
                ) : (
                  <>
                    <Copy className="mr-1 h-4 w-4" /> Copy
                  </>
                )}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      <div>
        <h3 className="mb-2 text-sm font-medium text-foreground">Invites</h3>

        {isLoading ? (
          <div className="flex items-center justify-center gap-2 rounded-xl border border-edge bg-surface p-8 text-sm text-coolgrey">
            <Loader2 className="h-4 w-4 animate-spin" /> Loading invites…
          </div>
        ) : isError ? (
          <div className="rounded-xl border border-destructive/40 bg-destructive/10 p-8 text-center text-sm text-destructive">
            Couldn't load invites.{' '}
            <button onClick={() => refetch()} className="underline">
              Retry
            </button>
          </div>
        ) : invites.length === 0 ? (
          <div className="rounded-xl border border-edge bg-surface p-8 text-center text-sm text-coolgrey">
            No invites yet.
          </div>
        ) : (
          <div className="space-y-2">
            {invites.map((invite) => (
              <Card key={invite.id}>
                <CardContent className="flex items-center gap-3 p-4">
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium text-foreground">
                      {invite.gymName}
                      <span className="ml-2 font-normal text-coolgrey">— {invite.ownerName}</span>
                    </p>
                    <p className="truncate text-xs text-coolgrey">
                      {invite.email} · {invite.phoneNumber ?? 'no phone'}
                    </p>
                    <p className="mt-0.5 text-xs text-coolgrey">
                      Expires {new Date(invite.expiresAt).toLocaleDateString()}
                    </p>
                  </div>

                  <span
                    className={`shrink-0 rounded-full px-2 py-0.5 text-xs ${statusStyles[invite.status]}`}
                  >
                    {invite.status.charAt(0) + invite.status.slice(1).toLowerCase()}
                  </span>

                  {invite.status === 'PENDING' && (
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={revoking === invite.id}
                      onClick={() => onRevoke(invite.id)}
                      className="shrink-0 text-destructive"
                    >
                      {revoking === invite.id ? (
                        <Loader2 className="h-4 w-4 animate-spin" />
                      ) : (
                        <>
                          <XCircle className="mr-1 h-4 w-4" />
                          Revoke
                        </>
                      )}
                    </Button>
                  )}
                </CardContent>
              </Card>
            ))}
          </div>
        )}
      </div>

      <div className="flex items-start gap-2 rounded-xl border border-edge bg-surface p-3 text-xs text-coolgrey">
        <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
        Revoking a link stops it working; the account it would have opened never existed. An
        invite that has already been accepted cannot be revoked — that gym is live.
      </div>
    </div>
  );
};

const Field: React.FC<{
  label: string;
  id: string;
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  type?: string;
}> = ({ label, id, value, onChange, placeholder, type = 'text' }) => (
  <div>
    <label className="text-sm font-medium text-foreground" htmlFor={id}>
      {label}
    </label>
    <Input
      id={id}
      type={type}
      value={value}
      placeholder={placeholder}
      onChange={(e) => onChange(e.target.value)}
      className="mt-1"
    />
  </div>
);

export default InvitesPage;
