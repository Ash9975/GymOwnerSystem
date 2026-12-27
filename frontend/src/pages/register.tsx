import React, { useEffect, useMemo, useState } from 'react';
import { useSearchParams, Link } from 'react-router-dom';
import { Dumbbell, Check, ArrowRight, Loader2, Phone, User, Mail, XCircle } from 'lucide-react';
import api from '@/services/api';
import type { MembershipPlan } from '@/types';

declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => { open: () => void };
  }
}

/** What a completed Razorpay checkout hands back to us. */
interface CheckoutResult {
  razorpay_order_id: string;
  razorpay_payment_id: string;
  razorpay_signature: string;
}

interface RazorpayOrder {
  registrationId: string;
  orderId: string;
  amount: number;
  currency: string;
  keyId: string;
  description: string;
}

/**
 * The page a prospective member lands on after scanning the gym's QR code.
 *
 * Deliberately public (no auth), mobile-first and short: name, phone, plan,
 * pay. Every field is at least 48px tall because the person filling it in is
 * standing at the front desk holding a phone in one hand.
 *
 * Reached at /register?gym=<uuid> — the same URL encoded in the printed QR.
 */
export const RegisterPage: React.FC = () => {
  const [searchParams] = useSearchParams();
  const gymId = searchParams.get('gym');

  const [plans, setPlans] = useState<MembershipPlan[]>([]);
  const [loadingPlans, setLoadingPlans] = useState(true);
  const [plansError, setPlansError] = useState<string | null>(null);

  // null = still asking. False = the gym has no Razorpay keys yet, so "Pay
  // online" is shown disabled with the reason rather than failing at the end.
  const [onlineAvailable, setOnlineAvailable] = useState<boolean | null>(null);

  const [fullName, setFullName] = useState('');
  const [phoneNumber, setPhoneNumber] = useState('');
  const [email, setEmail] = useState('');
  const [selectedPlanId, setSelectedPlanId] = useState('');
  const [paymentMethod, setPaymentMethod] = useState<'CASH' | 'RAZORPAY'>('CASH');

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<
    { reference: string; paid: boolean; paymentSkipped: boolean } | null
  >(null);

  useEffect(() => {
    if (!gymId) {
      setPlansError('This QR code is missing its gym reference. Ask the front desk to register you.');
      setLoadingPlans(false);
      return;
    }

    let cancelled = false;

    api
      .get<MembershipPlan[]>('/public/plans', { params: { gymId } })
      .then((res) => {
        if (cancelled) return;
        setPlans(res.data);
        if (res.data.length > 0) setSelectedPlanId(res.data[0].id);
      })
      .catch(() => {
        if (!cancelled) setPlansError('Could not load membership plans. Check your connection and retry.');
      })
      .finally(() => {
        if (!cancelled) setLoadingPlans(false);
      });

    api
      .get<{ configured: boolean }>('/public/razorpay/status', { params: { gymId } })
      .then((res) => {
        if (!cancelled) setOnlineAvailable(Boolean(res.data.configured));
      })
      .catch(() => {
        // Unknown is the same as "not set up": never offer a path that will
        // fail after someone has typed their whole form in.
        if (!cancelled) setOnlineAvailable(false);
      });

    return () => {
      cancelled = true;
    };
  }, [gymId]);

  const selectedPlan = useMemo(
    () => plans.find((p) => p.id === selectedPlanId),
    [plans, selectedPlanId]
  );

  // 10-15 digits, matching the server-side @Pattern so we fail before the round trip.
  const phoneValid = /^[0-9]{10,15}$/.test(phoneNumber);
  const payingOnline = paymentMethod === 'RAZORPAY';
  const onlineBlocked = payingOnline && onlineAvailable === false;
  const canSubmit = Boolean(fullName.trim() && phoneValid && selectedPlanId && !submitting && !onlineBlocked);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canSubmit) return;

    setSubmitting(true);
    setError(null);

    try {
      // 1. Get in the queue. Same request either way — only the payment step
      //    branches, and the owner approves both.
      const res = await api.post<{ registrationId: string }>('/public/register', {
        fullName: fullName.trim(),
        phoneNumber,
        email: email.trim() || undefined,
        selectedPlanId,
        gymId,
        paymentMethod,
      });
      const registrationId = res.data.registrationId;

      if (!payingOnline) {
        setResult({ reference: registrationId, paid: false, paymentSkipped: false });
        return;
      }

      // 2. Ask the server for an order priced from the plan the visitor
      //    picked — the browser never gets to name its own amount.
      const orderRes = await api.post<RazorpayOrder>('/public/razorpay/order', {
        registrationId,
      });

      // 3. Hand over to Razorpay's checkout.
      const checkout = await openCheckout(orderRes.data, {
        name: fullName.trim(),
        contact: phoneNumber,
        email: email.trim() || undefined,
      });

      if (!checkout) {
        // Closed or failed. The join request already exists, so show the
        // reference and say plainly that no money changed hands.
        setResult({ reference: registrationId, paid: false, paymentSkipped: true });
        return;
      }

      // 4. Prove to our own server that Razorpay actually charged it.
      await api.post('/public/razorpay/verify', {
        registrationId,
        orderId: checkout.razorpay_order_id,
        paymentId: checkout.razorpay_payment_id,
        signature: checkout.razorpay_signature,
      });

      setResult({ reference: registrationId, paid: true, paymentSkipped: false });
    } catch (err: any) {
      const detail =
        err?.response?.data?.message ||
        err?.response?.data?.messages?.phoneNumber ||
        'Could not submit your details. Please try again.';
      setError(detail);
    } finally {
      setSubmitting(false);
    }
  };

  // ── Result state ─────────────────────────────────────────────────────────
  if (result) {
    const headline = result.paid
      ? 'Payment received'
      : result.paymentSkipped
        ? 'Payment not completed'
        : "You're in the queue";

    const detail = result.paid
      ? "We've got your payment. The gym will confirm your membership and you'll get a WhatsApp message once it's live."
      : result.paymentSkipped
        ? 'Your details are in, but no money was taken. You can pay at the gym when you arrive.'
        : "Your details are in. The gym will confirm and activate your membership — you'll get a WhatsApp message once it's live.";

    return (
      <Shell>
        <div
          className={`rounded-xl border p-6 text-center ${
            result.paid
              ? 'border-electric/40 bg-electric/10'
              : 'border-warning/40 bg-warning/10'
          }`}
        >
          <span
            className={`mx-auto flex h-14 w-14 items-center justify-center rounded-full ${
              result.paid ? 'bg-electric' : 'bg-warning'
            }`}
          >
            {result.paid ? (
              <Check className="h-7 w-7 text-charcoal" strokeWidth={3} />
            ) : (
              <XCircle className="h-7 w-7 text-charcoal" strokeWidth={2.5} />
            )}
          </span>
          <h1 className="mt-4 text-2xl font-bold text-foreground">{headline}</h1>
          <p className="mt-2 text-sm leading-relaxed text-coolgrey">{detail}</p>
          <p className="mt-4 text-xs uppercase tracking-wider text-coolgrey">Reference</p>
          <p className="mt-1 break-all font-mono text-sm text-electric">{result.reference}</p>
        </div>
        <Link
          to="/login"
          className="mt-6 flex h-12 items-center justify-center rounded-md border border-edge text-sm font-medium text-foreground transition-colors hover:border-electric hover:text-electric"
        >
          Gym owner? Sign in
        </Link>
      </Shell>
    );
  }

  // ── Form state ───────────────────────────────────────────────────────────
  return (
    <Shell>
      <form onSubmit={handleSubmit} className="space-y-5">
        <div>
          <h1 className="text-2xl font-bold text-foreground">Join the gym</h1>
        </div>

        {plansError && (
          <p className="rounded-md border border-destructive/40 bg-destructive/10 p-3 text-sm text-destructive">
            {plansError}
          </p>
        )}

        {/* Plan picker — cards, not a dropdown: one thumb-tap each. */}
        <fieldset>
          <legend className="mb-2 text-sm font-medium text-foreground">Choose your plan</legend>
          {loadingPlans ? (
            <div className="flex items-center gap-2 rounded-md border border-edge p-4 text-sm text-coolgrey">
              <Loader2 className="h-4 w-4 animate-spin" /> Loading plans…
            </div>
          ) : (
            <div className="space-y-3">
              {plans.map((plan) => {
                const active = plan.id === selectedPlanId;
                return (
                  <button
                    type="button"
                    key={plan.id}
                    onClick={() => setSelectedPlanId(plan.id)}
                    className={`flex w-full items-center gap-3 rounded-lg border p-4 text-left transition-colors ${
                      active
                        ? 'border-electric bg-electric/10'
                        : 'border-edge bg-surface active:bg-foreground/5'
                    }`}
                  >
                    <span
                      className={`flex h-5 w-5 shrink-0 items-center justify-center rounded-full border-2 ${
                        active ? 'border-electric bg-electric' : 'border-coolgrey'
                      }`}
                    >
                      {active && <Check className="h-3 w-3 text-charcoal" strokeWidth={4} />}
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="block truncate font-medium text-foreground">{plan.name}</span>
                      <span className="block text-xs text-coolgrey">
                        {plan.durationMonths} month{plan.durationMonths > 1 ? 's' : ''}
                      </span>
                    </span>
                    <span className="shrink-0 font-display text-xl font-bold text-foreground">
                      ₹{Number(plan.basePrice).toLocaleString('en-IN')}
                    </span>
                  </button>
                );
              })}
              {!loadingPlans && plans.length === 0 && !plansError && (
                <p className="rounded-md border border-edge p-4 text-sm text-coolgrey">
                  This gym hasn't published any plans yet. Ask at the front desk.
                </p>
              )}
            </div>
          )}
        </fieldset>

        <Field icon={User} label="Full name">
          <input
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
            autoComplete="name"
            placeholder="e.g. Rahul Sharma"
            className="h-12 w-full rounded-md border border-edge bg-surface px-3 text-base text-foreground placeholder:text-coolgrey focus:border-electric focus:outline-none"
          />
        </Field>

        <Field icon={Phone} label="WhatsApp number">
          <input
            value={phoneNumber}
            onChange={(e) => setPhoneNumber(e.target.value.replace(/[^0-9]/g, ''))}
            inputMode="numeric"
            autoComplete="tel"
            placeholder="10-digit mobile number"
            className="h-12 w-full rounded-md border border-edge bg-surface px-3 text-base text-foreground placeholder:text-coolgrey focus:border-electric focus:outline-none"
          />
          {phoneNumber.length > 0 && !phoneValid && (
            <p className="mt-1 text-xs text-warning">Enter a valid mobile number.</p>
          )}
          <p className="mt-1 text-xs text-coolgrey">We send your join and renewal messages here.</p>
        </Field>

        <Field icon={Mail} label="Email (optional)">
          <input
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            type="email"
            inputMode="email"
            autoComplete="email"
            placeholder="you@example.com"
            className="h-12 w-full rounded-md border border-edge bg-surface px-3 text-base text-foreground placeholder:text-coolgrey focus:border-electric focus:outline-none"
          />
        </Field>

        <fieldset>
          <legend className="mb-2 text-sm font-medium text-foreground">Payment</legend>
          <div className="grid grid-cols-2 gap-3">
            {(
              [
                { value: 'CASH', label: 'Pay at gym', hint: 'Cash or UPI on arrival' },
                {
                  value: 'RAZORPAY',
                  label: 'Pay online',
                  hint: onlineAvailable === null
                    ? 'Checking…'
                    : onlineAvailable
                      ? 'Card, UPI, netbanking'
                      : 'Not set up yet',
                },
              ] as const
            ).map((opt) => {
              const disabled = opt.value === 'RAZORPAY' && onlineAvailable === false;
              const active = paymentMethod === opt.value && !disabled;
              return (
                <button
                  type="button"
                  key={opt.value}
                  disabled={disabled}
                  onClick={() => !disabled && setPaymentMethod(opt.value)}
                  className={`rounded-lg border p-3 text-left transition-colors disabled:opacity-45 ${
                    active
                      ? 'border-electric bg-electric/10'
                      : 'border-edge bg-surface active:bg-foreground/5'
                  }`}
                >
                  <span className="block text-sm font-medium text-foreground">{opt.label}</span>
                  <span className="mt-0.5 block text-xs text-coolgrey">{opt.hint}</span>
                </button>
              );
            })}
          </div>

          {payingOnline && onlineAvailable && selectedPlan && (
            <p className="mt-2 text-xs text-coolgrey">
              You'll pay ₹{Number(selectedPlan.basePrice).toLocaleString('en-IN')} on the next
              screen, then the gym confirms your membership.
            </p>
          )}
        </fieldset>

        {error && (
          <p className="rounded-md border border-destructive/40 bg-destructive/10 p-3 text-sm text-destructive">
            {error}
          </p>
        )}

        {selectedPlan && (
          <div className="flex items-center justify-between rounded-md border border-edge bg-surface px-4 py-3">
            <span className="text-sm text-coolgrey">Due today</span>
            <span className="font-display text-2xl font-bold text-electric">
              ₹{Number(selectedPlan.basePrice).toLocaleString('en-IN')}
            </span>
          </div>
        )}

        <button
          type="submit"
          disabled={!canSubmit}
          className="flex h-14 w-full items-center justify-center gap-2 rounded-md bg-electric text-base font-bold uppercase tracking-wide text-charcoal transition-opacity disabled:opacity-40"
        >
          {submitting ? (
            <Loader2 className="h-5 w-5 animate-spin" />
          ) : (
            <>
              {payingOnline ? 'Pay & register' : 'Complete registration'}{' '}
              <ArrowRight className="h-5 w-5" />
            </>
          )}
        </button>

        <p className="text-center text-xs text-coolgrey">
          Gym owner?{' '}
          <Link to="/login" className="text-electric underline-offset-2 hover:underline">
            Sign in to your dashboard
          </Link>
        </p>
      </form>
    </Shell>
  );
};

/** Centred single-column shell — a phone held in one hand, never a desktop grid. */
const Shell: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <div className="min-h-dvh bg-background px-4 pb-8 pt-[calc(env(safe-area-inset-top)_+_2rem)]">
    <div className="mx-auto w-full max-w-md">
      <div className="mb-6 flex items-center gap-2">
        <span className="flex h-9 w-9 items-center justify-center rounded-md bg-electric">
          <Dumbbell className="h-5 w-5 text-charcoal" />
        </span>
        <span className="font-display text-xl font-bold uppercase tracking-widest text-foreground">
          IronPulse
        </span>
      </div>
      {children}
    </div>
  </div>
);

interface FieldProps {
  icon: React.ElementType;
  label: string;
  children: React.ReactNode;
}

const Field: React.FC<FieldProps> = ({ icon: Icon, label, children }) => (
  <div>
    <label className="mb-1.5 flex items-center gap-1.5 text-sm font-medium text-foreground">
      <Icon className="h-4 w-4 text-electric" />
      {label}
    </label>
    {children}
  </div>
);

/**
 * Load Razorpay's checkout script on demand.
 *
 * It is ~40kB of someone else's code that only matters when the visitor chose
 * to pay online, so it is fetched at that moment rather than on first paint —
 * and it is the one external script the page needs.
 */
function loadCheckoutScript(): Promise<boolean> {
  if (window.Razorpay) return Promise.resolve(true);

  return new Promise((resolve) => {
    const existing = document.querySelector<HTMLScriptElement>('script[data-razorpay]');
    if (existing) {
      existing.addEventListener('load', () => resolve(true));
      existing.addEventListener('error', () => resolve(false));
      return;
    }

    const script = document.createElement('script');
    script.src = 'https://checkout.razorpay.com/v1/checkout.js';
    script.async = true;
    script.dataset.razorpay = 'true';
    script.onload = () => resolve(true);
    script.onerror = () => resolve(false);
    document.body.appendChild(script);
  });
}

/**
 * Open Razorpay's checkout and wait for it to finish.
 *
 * Resolves with the checkout's response on success and null when the sheet is
 * dismissed — the caller has to be able to tell "paid" from "changed their
 * mind", because only one of those should record money.
 */
async function openCheckout(
  order: RazorpayOrder,
  prefill: { name: string; contact: string; email?: string }
): Promise<CheckoutResult | null> {
  const loaded = await loadCheckoutScript();
  if (!loaded || !window.Razorpay) {
    throw new Error('Could not load the payment window. Check your connection and try again.');
  }

  return new Promise<CheckoutResult | null>((resolve) => {
    let settled = false;
    const finish = (value: CheckoutResult | null) => {
      if (settled) return;
      settled = true;
      resolve(value);
    };

    const checkout = new window.Razorpay!({
      key: order.keyId,
      order_id: order.orderId,
      amount: order.amount,
      currency: order.currency,
      name: 'Gym membership',
      description: order.description,
      prefill: {
        name: prefill.name,
        contact: prefill.contact,
        ...(prefill.email ? { email: prefill.email } : {}),
      },
      theme: { color: '#C6FF00' },
      handler: (response: CheckoutResult) => finish(response),
      modal: { ondismiss: () => finish(null) },
    });

    checkout.open();
  });
}
