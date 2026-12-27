import React, { useMemo, useState } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Input } from '@/components/ui/input';
import {
  Search,
  Phone,
  Loader2,
  RefreshCw,
  CheckCircle2,
  AlertTriangle,
  UserCheck,
  QrCode,
  MessageCircle,
} from 'lucide-react';
import { formatCurrency, formatDate } from '@/lib/utils';
import { memberAPI, registrationAPI } from '@/services/api';
import type { Member } from '@/types';

/**
 * Member list with the renewal action attached.
 *
 * The "Renew" button is the whole point of this screen for an owner: tap it
 * when money changes hands and the membership rolls forward while the member
 * gets their confirmation on WhatsApp. It sits on every row, not behind a
 * detail view, because it's the action taken standing at the desk.
 */
export const MembersPage: React.FC = () => {
  const queryClient = useQueryClient();
  const [search, setSearch] = useState('');
  const [notice, setNotice] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  // Set alongside a successful approval when the fee is still outstanding —
  // the owner has to know they approved a member who hasn't paid yet.
  const [pendingPaymentNote, setPendingPaymentNote] = useState<string | null>(null);
  // Set when the active WhatsApp driver is the tap-to-send deep link, which
  // hands back a URL instead of sending — the owner needs somewhere to tap.
  const [welcomeLink, setWelcomeLink] = useState<string | null>(null);

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ['members', search],
    queryFn: () => memberAPI.getAll({ search: search || undefined }).then((r) => r.data),
    // Debounce-ish: don't hammer the API on every keystroke.
    placeholderData: (prev) => prev,
  });

  const renew = useMutation({
    mutationFn: (id: string) => memberAPI.renew(id),
    onSuccess: (res) => {
      setNotice({ kind: 'ok', text: res.data.message });
      setWelcomeLink(null);
      setPendingPaymentNote(null);
      queryClient.invalidateQueries({ queryKey: ['members'] });
      queryClient.invalidateQueries({ queryKey: ['dashboard-stats'] });
      queryClient.invalidateQueries({ queryKey: ['expiring'] });
    },
    onError: (err: any) => {
      setNotice({
        kind: 'err',
        text: err?.response?.data?.message || 'Could not renew that membership.',
      });
    },
  });

  // Joins submitted via the printed QR. This is the queue the owner clears —
  // approving one is what turns a scan into a member on the list below.
  const pendingJoins = useQuery({
    queryKey: ['pending-joins'],
    queryFn: () => registrationAPI.getPending().then((r) => r.data),
    staleTime: 30 * 1000,
  });

  const approve = useMutation({
    mutationFn: (id: string) => registrationAPI.approve(id),
    onSuccess: (res) => {
      const status = res.data.whatsappStatus;
      setWelcomeLink(res.data.whatsappLink || null);
      setPendingPaymentNote(res.data.paymentNote || null);
      setNotice({
        kind: 'ok',
        text:
          res.data.message +
          (status === 'SENT'
            ? ' The welcome WhatsApp went out.'
            : status === 'PENDING'
              ? ' The welcome message is ready to send.'
              : status === 'FAILED'
                ? ' The welcome WhatsApp could not be sent — try sending it again from Settings.'
                : ''),
      });
      queryClient.invalidateQueries({ queryKey: ['pending-joins'] });
      queryClient.invalidateQueries({ queryKey: ['members'] });
      queryClient.invalidateQueries({ queryKey: ['dashboard-stats'] });
      queryClient.invalidateQueries({ queryKey: ['expiring'] });
    },
    onError: (err: any) => {
      setWelcomeLink(null);
      setPendingPaymentNote(null);
      setNotice({
        kind: 'err',
        text: err?.response?.data?.message || 'Could not approve that join request.',
      });
    },
  });

  const members = useMemo(() => {
    // Spring pages serialise as `content`; the old `data` read silently
    // produced an empty list no matter how many members existed.
    const raw: any[] = data?.content ?? [];
    return raw.map((m) => ({
      id: m.id,
      name: m.fullName,
      phone: m.phoneNumber,
      expiry: m.membershipExpiryDate,
      amount: m.membershipAmount ?? 0,
      status: deriveStatus(m),
    }));
  }, [data]);

  return (
    <div className="space-y-4">
      <div>
        <h2 className="text-xl font-bold text-foreground">Members</h2>
        <p className="text-xs text-coolgrey">
          {isLoading ? 'Loading…' : `${members.length} member${members.length === 1 ? '' : 's'}`}
        </p>
      </div>

      {/* Renewal / approval feedback — replaces a toast, which mobile browsers eat */}
      {notice && (
        <div
          className={`rounded-md border p-3 text-sm ${
            notice.kind === 'ok'
              ? 'border-electric/40 bg-electric/10 text-electric'
              : 'border-destructive/40 bg-destructive/10 text-destructive'
          }`}
        >
          <p className="flex items-start gap-2">
            {notice.kind === 'ok' ? (
              <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
            ) : (
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
            )}
            {notice.text}
          </p>

          {/* An approved join whose online payment never arrived still owes money. */}
          {notice.kind === 'ok' && pendingPaymentNote && (
            <p className="mt-2 flex items-start gap-2 text-warning">
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
              {pendingPaymentNote}
            </p>
          )}

          {/* Tap-to-send driver: hand the owner the pre-filled conversation */}
          {welcomeLink && (
            <a
              href={welcomeLink}
              target="_blank"
              rel="noopener noreferrer"
              className="mt-3 flex h-11 items-center justify-center gap-2 rounded-md bg-electric px-4 text-sm font-bold text-charcoal"
            >
              <MessageCircle className="h-4 w-4" />
              Open WhatsApp to send the welcome
            </a>
          )}
        </div>
      )}

      {/* ── Joins waiting on you ── */}
      {(pendingJoins.data?.length ?? 0) > 0 && (
        <Card className="border-electric/40">
          <CardHeader className="pb-2">
            <CardTitle className="flex items-center gap-2 text-foreground">
              <QrCode className="h-4 w-4 text-electric" />
              New joins
              <span className="ml-auto rounded-full bg-electric px-2 py-0.5 text-xs font-bold text-charcoal">
                {pendingJoins.data!.length}
              </span>
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3 p-4 pt-0">
            {pendingJoins.data!.map((join) => (
              <div key={join.id} className="rounded-lg border border-edge bg-surface p-4">
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h4 className="truncate font-medium text-foreground">{join.fullName}</h4>
                    <p className="mt-0.5 text-xs text-coolgrey">
                      {join.planName ?? 'Plan not chosen'} ·{' '}
                      {join.paymentMethod === 'RAZORPAY' ? 'Paying online' : 'Paying at gym'}
                    </p>
                    <p className="mt-0.5 text-xs text-coolgrey">
                      Asked {join.createdAt ? formatDate(join.createdAt) : 'recently'}
                    </p>
                  </div>
                </div>

                <div className="mt-3 flex items-center gap-2">
                  <a
                    href={`tel:${join.phoneNumber}`}
                    className="flex h-11 items-center gap-1.5 rounded-md border border-edge px-3 text-sm text-coolgrey"
                  >
                    <Phone className="h-4 w-4" />
                    Call
                  </a>
                  <button
                    onClick={() => {
                      setNotice(null);
                      approve.mutate(join.id);
                    }}
                    disabled={approve.isPending && approve.variables === join.id}
                    className="flex h-11 flex-1 items-center justify-center gap-1.5 rounded-md bg-electric px-4 text-sm font-bold text-charcoal disabled:opacity-50"
                  >
                    {approve.isPending && approve.variables === join.id ? (
                      <Loader2 className="h-4 w-4 animate-spin" />
                    ) : (
                      <UserCheck className="h-4 w-4" />
                    )}
                    Approve & activate
                  </button>
                </div>
              </div>
            ))}
          </CardContent>
        </Card>
      )}

      {/* Search + refresh */}
      <Card>
        <CardContent className="p-4">
          <div className="flex gap-2">
            <div className="relative flex-1">
              <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-coolgrey" />
              <Input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search name or phone…"
                className="h-12 pl-10 text-base"
                inputMode="search"
              />
            </div>
            <button
              onClick={() => refetch()}
              aria-label="Refresh members"
              className="flex h-12 w-12 shrink-0 items-center justify-center rounded-md border border-edge text-coolgrey"
            >
              <RefreshCw className={`h-4 w-4 ${isFetching ? 'animate-spin' : ''}`} />
            </button>
          </div>
        </CardContent>
      </Card>

      {/* List */}
      <Card>
        <CardContent className="p-0">
          {isLoading ? (
            <div className="flex items-center justify-center gap-2 p-8 text-sm text-coolgrey">
              <Loader2 className="h-4 w-4 animate-spin" /> Loading members…
            </div>
          ) : isError ? (
            <div className="p-8 text-center text-sm text-coolgrey">
              Couldn't load members.{' '}
              <button onClick={() => refetch()} className="text-electric underline">
                Retry
              </button>
            </div>
          ) : members.length === 0 ? (
            <div className="p-8 text-center text-sm text-coolgrey">
              {search ? `No member matches "${search}".` : 'No members yet — scan a QR to add one.'}
            </div>
          ) : (
            <div className="divide-y divide-edge">
              {members.map((member) => (
                <div key={member.id} className="p-4">
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <h4 className="truncate font-medium text-foreground">{member.name}</h4>
                      <p className="mt-0.5 text-xs text-coolgrey">
                        {member.expiry ? `Expires ${formatDate(member.expiry)}` : 'No expiry set'}
                      </p>
                    </div>
                    <span
                      className={`shrink-0 rounded-full px-2 py-0.5 text-xs ${
                        member.status === 'Active'
                          ? 'bg-electric/15 text-electric'
                          : member.status === 'Expiring'
                            ? 'bg-warning/15 text-warning'
                            : 'bg-destructive/15 text-destructive'
                      }`}
                    >
                      {member.status}
                    </span>
                  </div>

                  <div className="mt-3 flex items-center justify-between gap-2">
                    <a
                      href={`tel:${member.phone}`}
                      className="flex h-11 items-center gap-1.5 rounded-md border border-edge px-3 text-sm text-coolgrey"
                    >
                      <Phone className="h-4 w-4" />
                      Call
                    </a>

                    <div className="flex items-center gap-3">
                      {member.amount > 0 && (
                        <span className="text-sm font-medium text-foreground">
                          {formatCurrency(member.amount)}
                        </span>
                      )}
                      <button
                        onClick={() => {
                          setNotice(null);
                          renew.mutate(member.id);
                        }}
                        disabled={renew.isPending && renew.variables === member.id}
                        className="flex h-11 items-center gap-1.5 rounded-md bg-electric px-4 text-sm font-bold text-charcoal disabled:opacity-50"
                      >
                        {renew.isPending && renew.variables === member.id ? (
                          <Loader2 className="h-4 w-4 animate-spin" />
                        ) : (
                          <RefreshCw className="h-4 w-4" />
                        )}
                        Renew
                      </button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
};

/** Active → Expiring (≤7 days) → Expired, derived from the expiry date alone. */
function deriveStatus(member: Member): 'Active' | 'Expiring' | 'Expired' {
  if (!member.membershipExpiryDate) return 'Active';
  const expiry = new Date(member.membershipExpiryDate).getTime();
  const now = Date.now();
  if (expiry < now) return 'Expired';
  if (expiry - now <= 7 * 24 * 60 * 60 * 1000) return 'Expiring';
  return 'Active';
}

