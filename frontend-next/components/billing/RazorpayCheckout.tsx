'use client';

import React, { useEffect, useRef } from 'react';

declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => { open: () => void };
  }
}

const CHECKOUT_JS = 'https://checkout.razorpay.com/v1/checkout.js';
let scriptPromise: Promise<void> | null = null;

function loadCheckoutJs(): Promise<void> {
  if (typeof window === 'undefined') return Promise.reject(new Error('no window'));
  if (window.Razorpay) return Promise.resolve();
  if (!scriptPromise) {
    scriptPromise = new Promise((resolve, reject) => {
      const script = document.createElement('script');
      script.src = CHECKOUT_JS;
      script.async = true;
      script.onload = () => resolve();
      script.onerror = () => reject(new Error('Could not load the payment checkout'));
      document.body.appendChild(script);
    });
  }
  return scriptPromise;
}

export type CheckoutSession = {
  paymentId: number;
  orderId: string;
  amount: number;
  currency: string;
  keyId: string;
  planKey: string;
  months: number;
  amountInr: number;
};

/**
 * Opens Razorpay's hosted Checkout. Card/UPI details never touch our app —
 * Razorpay returns only ids + a signature we verify server-side.
 */
export function RazorpayCheckout({
  session,
  onSuccess,
  onCancel,
  onFailed,
}: {
  session: CheckoutSession;
  onSuccess: (payload: { razorpay_payment_id: string; razorpay_signature: string }) => void;
  onCancel: () => void;
  onFailed: (message: string) => void;
}) {
  const handled = useRef(false);

  useEffect(() => {
    let cancelled = false;
    loadCheckoutJs()
      .then(() => {
        if (cancelled || !window.Razorpay) return;
        const rzp = new window.Razorpay({
          key: session.keyId,
          amount: session.amount,
          currency: session.currency,
          name: 'ClassSight',
          description: `${session.planKey} plan · ${session.months} month${session.months > 1 ? 's' : ''}`,
          order_id: session.orderId,
          prefill: {},
          theme: { color: '#047857' },
          handler: (response: { razorpay_payment_id: string; razorpay_signature: string }) => {
            if (!handled.current) {
              handled.current = true;
              onSuccess(response);
            }
          },
          modal: {
            ondismiss: () => {
              if (!handled.current) {
                handled.current = true;
                onCancel();
              }
            },
          },
        });
        rzp.open();
      })
      .catch(() => onFailed('Could not load the payment checkout. Check your connection and try again.'));
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [session.orderId]);

  return null;
}
