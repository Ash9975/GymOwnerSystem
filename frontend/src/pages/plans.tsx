import React from 'react';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Loader2, RefreshCw } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { planAPI } from '@/services/api';
import { formatCurrency } from '@/lib/utils';

/**
 * The plans a member can pick from on the printed QR form.
 *
 * Read-only here on purpose: creating and pricing plans is a one-time setup
 * task, and the backend owns the "plan belongs to this gym" rules — so this
 * screen shows what's live rather than offering buttons that half-work.
 */
export const PlansPage: React.FC = () => {
  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ['plans'],
    queryFn: () => planAPI.getAll().then((r) => r.data),
    placeholderData: (prev) => prev,
  });

  const plans = data ?? [];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-bold text-foreground">Membership plans</h2>
          <p className="text-xs text-coolgrey">
            {isLoading ? 'Loading…' : `${plans.length} plan${plans.length === 1 ? '' : 's'}`}
          </p>
        </div>
        <button
          onClick={() => refetch()}
          aria-label="Refresh plans"
          className="flex h-11 w-11 items-center justify-center rounded-md border border-edge text-coolgrey"
        >
          <RefreshCw className={`h-4 w-4 ${isFetching ? 'animate-spin' : ''}`} />
        </button>
      </div>

      {isLoading ? (
        <div className="flex items-center justify-center gap-2 rounded-xl border border-edge bg-surface p-8 text-sm text-coolgrey">
          <Loader2 className="h-4 w-4 animate-spin" /> Loading plans…
        </div>
      ) : isError ? (
        <div className="rounded-xl border border-destructive/40 bg-destructive/10 p-8 text-center text-sm text-destructive">
          Couldn't load plans.{' '}
          <button onClick={() => refetch()} className="underline">
            Retry
          </button>
        </div>
      ) : plans.length === 0 ? (
        <div className="rounded-xl border border-edge bg-surface p-8 text-center text-sm text-coolgrey">
          No plans yet — members won't be able to pick one on the join form.
        </div>
      ) : (
        <div className="space-y-3">
          {plans.map((plan) => (
            <Card key={plan.id}>
              <CardHeader className="pb-2">
                <CardTitle className="text-base">{plan.name}</CardTitle>
              </CardHeader>
              <CardContent>
                <div className="flex items-center justify-between">
                  <div>
                    <p className="text-sm text-coolgrey">
                      {plan.durationMonths} month{plan.durationMonths > 1 ? 's' : ''}
                    </p>
                    <p className="text-lg font-bold text-foreground">
                      {formatCurrency(plan.basePrice)}
                    </p>
                  </div>
                  <span
                    className={`text-xs px-2 py-0.5 rounded-full ${
                      plan.isActive ? 'bg-electric/15 text-electric' : 'bg-foreground/10 text-coolgrey'
                    }`}
                  >
                    {plan.isActive ? 'Active' : 'Inactive'}
                  </span>
                </div>
              </CardContent>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
};
