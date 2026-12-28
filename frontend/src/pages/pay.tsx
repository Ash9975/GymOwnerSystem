import React, { useCallback, useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import { Check, Loader2, XCircle, CalendarClock, Wallet } from 'lucide-react';
import api from '@/services/api';
import { Shell } from '@/components/Shell';
import { openCheckout, type RazorpayOrder, type CheckoutResult } from '@/lib/razorpayCheckout';

/** What GET /api/public/pay/{token} answers with. */
interface PaymentDetails {
  memberName: string;
  phoneMasked: string;
  gymName: string | null;
  planName: string;
  amount: number;
  expiryDate: string | null;
  daysLeft: number;
  expired: boolean;
  razorpayConfigured: boolean;
}

/**
 * The page behind the link in an expiry reminder.
 *
 * Reached at /pay/{token} with no sign-in — the member has an account
 * nowhere, only the token their WhatsApp carried. It shows the bill, takes
 * the money, and gets out of the way. Deliberately narrow: nothing here
 * lists members, reads history, or lets the visitor change what they owe.
 */
export const PayPage: React.FC = () => {
  const { token = '' } = useParams<{ token: string }>();

  const [details, setDetails] = useState<PaymentDetails | null>(null);
  const [loading, setLoading] = useState(true);
  const [invalid, setInvalid] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [paying, setPaying] = useState(false);
  const [paid, setPaid] = useState(false);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);

    api
      .get<PaymentDetails>(`/public/pay/${encodeURIComponent(token)}`)
      .then((res) => {
        if (!cancelled) setDetails(res.data);
      })
      .catch((err) => {
        // 404 means the token is unknown or was revoked — say so plainly
        // rather than showing a generic failure the member can't act on.
        if (!cancelled && err?.response?.status === 404) setInvalid(true);
        else if (!cancelled)
          setError(err?.response?.data?.message || 'Could not load your membership details.');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [token]);

  const handlePay = useCallback(async () => {
    if (!details) return;
    setPaying(true);
    setError(null);

    try {
      // The server prices this from the member's plan — the browser never
      // names an amount, so it can only ever be asked to pay the real fee.
      const orderRes = await api.post<RazorpayOrder>(
        `/public/pay/${encodeURIComponent(token)}/order`
      );

      const checkout = await openCheckout(orderRes.data, {
        name: details.memberName,
        contact: details.phoneMasked,
      });

      // Dismissed without paying: not an error, just say nothing happened.
      if (!checkout) return;

      await api.post(`/public/pay/${encodeURIComponent(token)}/verify`, {
        orderId: checkout.razorpay_order_id,
        paymentId: checkout.razorpay_payment_id,
        signature: checkout.razorpay_signature,
      });

      setPaid(true);
    } catch (err: any) {
      setError(
        err?.response?.data?.message ||
          err?.message ||
          'Could not complete the payment. Nothing was charged.'
      );
    } finally {
      setPaying(false);
    }
  }, [details, token]);

  // ── Loading ──────────────────────────────────────────────────────────────
  if (loading) {
    return (
      <Shell>
        <div className="flex flex-col items-center gap-3 py-16 text-coolgrey">
          <Loader2 className="h-8 w-8 animate-spin text-electric" />
          <p className="text-sm">Checking your membership…</p>
        </div>
      </Shell>
    );
  }

  // ── Bad or revoked token ─────────────────────────────────────────────────
  if (invalid || !details) {
    return (
      <Shell>
        <div className="rounded-xl border border-edge bg-surface p-6 text-center">
          <span className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-warning">
            <XCircle className="h-7 w-7 text-charcoal" strokeWidth={2.5} />
          </span>
          <h1 className="mt-4 text-2xl font-bold text-foreground">Link not valid</h1>
          <p className="mt-2 text-sm leading-relaxed text-coolgrey">
            {error ||
              'This payment link is no longer valid. Ask at the gym and they will sort you out.'}
          </p>
        </div>
      </Shell>
    );
  }

  const amountLabel = `₹${Number(details.amount).toLocaleString('en-IN')}`;

  // ── Paid ─────────────────────────────────────────────────────────────────
  if (paid) {
    return (
      <Shell>
        <div className="rounded-xl border border-electric/40 bg-electric/10 p-6 text-center">
          <span className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-electric">
            <Check className="h-7 w-7 text-charcoal" strokeWidth={2.5} />
          </span>
          <h1 className="mt-4 text-2xl font-bold text-foreground">Payment received</h1>
          <p className="mt-2 text-sm leading-relaxed text-coolgrey">
            Thank you, {details.memberName}. Your {details.planName} membership has been extended —
            a confirmation is on its way to your WhatsApp.
          </p>
        </div>
      </Shell>
    );
  }

  // ── The bill ─────────────────────────────────────────────────────────────
  return (
    <Shell>
      <div className="rounded-xl border border-edge bg-surface p-6">
        <p className="text-xs uppercase tracking-wider text-coolgrey">
          {details.gymName || 'Your gym'}
        </p>
        <h1 className="mt-1 text-2xl font-bold text-foreground">
          Hi {details.memberName}, you owe {amountLabel}
        </h1>

        <dl className="mt-5 space-y-3 text-sm">
          <div className="flex items-center justify-between gap-3">
            <dt className="flex items-center gap-2 text-coolgrey">
              <Wallet className="h-4 w-4" /> Plan
            </dt>
            <dd className="font-medium text-foreground">{details.planName}</dd>
          </div>
          <div className="flex items-center justify-between gap-3">
            <dt className="flex items-center gap-2 text-coolgrey">
              <CalendarClock className="h-4 w-4" /> {details.expired ? 'Expired on' : 'Valid till'}
            </dt>
            <dd className="font-medium text-foreground">{details.expiryDate || '—'}</dd>
          </div>
          <div className="flex items-center justify-between gap-3">
            <dt className="text-coolgrey">Amount due</dt>
            <dd className="font-display text-lg font-bold text-electric">{amountLabel}</dd>
          </div>
        </dl>

        {!details.expired && details.daysLeft <= 3 && (
          <p className="mt-4 rounded-lg border border-warning/40 bg-warning/10 p-3 text-xs leading-relaxed text-foreground">
            {details.daysLeft <= 0
              ? 'Your membership runs out today.'
              : `Your membership runs out in ${details.daysLeft} day${
                  details.daysLeft === 1 ? '' : 's'
                }.`}
          </p>
        )}
      </div>

      {error && (
        <p className="mt-4 rounded-lg border border-danger/40 bg-danger/10 p-3 text-sm text-foreground">
          {error}
        </p>
      )}

      {details.razorpayConfigured ? (
        <button
          type="button"
          onClick={handlePay}
          disabled={paying}
          className="mt-5 flex h-14 w-full items-center justify-center gap-2 rounded-md bg-electric text-base font-semibold text-charcoal transition-opacity hover:opacity-90 disabled:opacity-60"
        >
          {paying ? (
            <>
              <Loader2 className="h-5 w-5 animate-spin" /> Opening…
            </>
          ) : (
            <>Pay {amountLabel}</>
          )}
        </button>
      ) : (
        <div className="mt-5 rounded-md border border-edge p-4 text-center">
          <p className="text-sm font-medium text-foreground">Online payment isn't set up yet</p>
          <p className="mt-1 text-xs leading-relaxed text-coolgrey">
            Pay {amountLabel} at the gym — the front desk will extend your membership on the spot.
          </p>
        </div>
      )}

      <p className="mt-4 text-center text-xs text-coolgrey">
        Paying is handled by Razorpay. Your card details never touch this site.
      </p>
    </Shell>
  );
};

export default PayPage;
