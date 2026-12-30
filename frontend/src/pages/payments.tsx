import React from 'react';
import { Card, CardContent, CardHeader, CardTitle } from '../components/ui/card';
import { Loader2, RefreshCw } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { paymentAPI } from '../services/api';
import { formatCurrency, formatDate } from '../lib/utils';
import type { Payment } from '../types';

const statusStyles: Record<Payment['paymentStatus'], string> = {
  COMPLETED: 'bg-electric/15 text-electric',
  PENDING: 'bg-warning/15 text-warning',
  FAILED: 'bg-destructive/15 text-destructive',
  REFUNDED: 'bg-foreground/10 text-coolgrey',
};

const methodLabels: Record<Payment['paymentMethod'], string> = {
  CASH: 'Cash',
  RAZORPAY: 'Online',
  ONLINE_TRANSFER: 'Transfer',
};

/**
 * Money in, straight from `/api/payments`.
 *
 * Deliberately read-only: recording a payment happens where the money
 * actually changes hands — the Renew button on Members — so a second
 * "record payment" form here would only be a way to double-enter it.
 */
export const PaymentsPage: React.FC = () => {
  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ['payments'],
    queryFn: () => paymentAPI.getAll().then((r) => r.data),
    placeholderData: (prev) => prev,
  });

  const payments: Payment[] = data?.content ?? [];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-bold text-foreground">Payments</h2>
          <p className="text-xs text-coolgrey">
            {isLoading ? 'Loading…' : `${payments.length} transaction${payments.length === 1 ? '' : 's'}`}
          </p>
        </div>
        <button
          onClick={() => refetch()}
          aria-label="Refresh payments"
          className="flex h-11 w-11 items-center justify-center rounded-md border border-edge text-coolgrey"
        >
          <RefreshCw className={`h-4 w-4 ${isFetching ? 'animate-spin' : ''}`} />
        </button>
      </div>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-foreground">Recent payments</CardTitle>
        </CardHeader>
        <CardContent className="p-0">
          {isLoading ? (
            <div className="flex items-center justify-center gap-2 p-8 text-sm text-coolgrey">
              <Loader2 className="h-4 w-4 animate-spin" /> Loading payments…
            </div>
          ) : isError ? (
            <div className="p-8 text-center text-sm text-coolgrey">
              Couldn't load payments.{' '}
              <button onClick={() => refetch()} className="text-electric underline">
                Retry
              </button>
            </div>
          ) : payments.length === 0 ? (
            <div className="p-8 text-center text-sm text-coolgrey">
              No payments yet — renew a membership to record one.
            </div>
          ) : (
            <div className="divide-y divide-edge">
              {payments.map((payment) => (
                <div key={payment.id} className="flex items-center justify-between gap-3 p-4">
                  <div className="min-w-0">
                    <h4 className="truncate font-medium text-foreground">
                      {payment.memberName ?? 'Join request · awaiting approval'}
                    </h4>
                    <p className="text-xs text-coolgrey">
                      {payment.paymentDate ? formatDate(payment.paymentDate) : 'Today'} ·{' '}
                      {methodLabels[payment.paymentMethod] ?? payment.paymentMethod}
                    </p>
                  </div>
                  <div className="shrink-0 text-right">
                    <div className="font-medium text-foreground">{formatCurrency(payment.amount)}</div>
                    <span
                      className={`text-xs px-2 py-0.5 rounded-full ${
                        statusStyles[payment.paymentStatus] ?? 'bg-foreground/10 text-coolgrey'
                      }`}
                    >
                      {payment.paymentStatus}
                    </span>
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
