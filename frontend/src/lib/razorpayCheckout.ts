declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => { open: () => void };
  }
}

/** What a completed Razorpay checkout hands back to us. */
export interface CheckoutResult {
  razorpay_order_id: string;
  razorpay_payment_id: string;
  razorpay_signature: string;
}

/** An order the server created — the browser never gets to name a price. */
export interface RazorpayOrder {
  registrationId?: string | null;
  orderId: string;
  amount: number;
  currency: string;
  keyId: string;
  name?: string;
  description: string;
}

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
 *
 * Shared by the join form and the member's renewal page, which are the same
 * checkout pointed at two different orders.
 */
export async function openCheckout(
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
      name: order.name || 'Gym membership',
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
