import React from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Card, CardContent } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { setupAPI } from '@/services/invites';
import { useAuth } from '@/hooks/useAuth';
import {
  ArrowRight,
  CheckCircle2,
  CreditCard,
  KeyRound,
  ListChecks,
  Loader2,
  QrCode,
  RefreshCw,
} from 'lucide-react';

/**
 * Setup checklist: the four things a gym straight off an invite still needs
 * — something to sell, the keys to take money, a dashboard PIN, and the
 * signed QR to print. Every tick is read live from the gym's own rows, so
 * the page cannot claim something the database disagrees with, and it links
 * to the screens that already do the work instead of duplicating them.
 */
export const SetupPage: React.FC = () => {
  const { user } = useAuth();
  const navigate = useNavigate();

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ['setup-checklist'],
    queryFn: () => setupAPI.checklist().then((r) => r.data),
    placeholderData: (prev) => prev,
  });

  const items = [
    {
      key: 'plans',
      icon: ListChecks,
      title: 'Add membership plans',
      description: 'What members pick on the join form — name, length and price.',
      href: '/plans',
      cta: 'Add a plan',
      done: data?.plansConfigured ?? false,
    },
    {
      key: 'razorpay',
      icon: CreditCard,
      title: 'Add your Razorpay keys',
      description:
        'Needed only if members pay online. Skip it and the join form offers cash at the gym.',
      href: '/settings',
      cta: 'Open payment settings',
      done: data?.razorpayConfigured ?? false,
    },
    {
      key: 'pin',
      icon: KeyRound,
      title: 'Choose a dashboard PIN',
      description: 'A 4–6 digit code so the desk tablet can open the dashboard without a password.',
      href: '/settings',
      cta: 'Choose a PIN',
      done: data?.pinConfigured ?? false,
    },
    {
      key: 'qr',
      icon: QrCode,
      title: 'Download your join QR',
      description: 'The signed link members scan to join. Print it and put it on the wall.',
      href: '/scan',
      cta: 'Open my QR',
      done: data?.qrSigningConfigured ?? false,
    },
  ];

  const doneCount = items.filter((item) => item.done).length;

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-bold text-foreground">Finish setting up</h2>
          <p className="text-xs text-coolgrey">
            {isLoading
              ? 'Loading…'
              : isError
                ? "Couldn't load the checklist."
                : `${doneCount} of ${items.length} done`}
          </p>
        </div>
        <button
          onClick={() => refetch()}
          aria-label="Refresh checklist"
          className="flex h-11 w-11 items-center justify-center rounded-md border border-edge text-coolgrey"
        >
          <RefreshCw className={`h-4 w-4 ${isFetching ? 'animate-spin' : ''}`} />
        </button>
      </div>

      {data?.complete && (
        <div className="flex items-center gap-2 rounded-xl border border-electric/40 bg-electric/10 p-4 text-sm text-electric">
          <CheckCircle2 className="h-4 w-4 shrink-0" />
          Everything is in place — {user?.name ? `${user.name}'s ` : ''}gym is ready to open.
        </div>
      )}

      {isLoading ? (
        <div className="flex items-center justify-center gap-2 rounded-xl border border-edge bg-surface p-8 text-sm text-coolgrey">
          <Loader2 className="h-4 w-4 animate-spin" /> Loading checklist…
        </div>
      ) : isError ? (
        <div className="rounded-xl border border-destructive/40 bg-destructive/10 p-8 text-center text-sm text-destructive">
          Couldn't load the checklist.{' '}
          <button onClick={() => refetch()} className="underline">
            Retry
          </button>
        </div>
      ) : (
        <div className="space-y-3">
          {items.map((item) => {
            const Icon = item.icon;
            return (
              <Card key={item.key} className={item.done ? 'opacity-70' : ''}>
                <CardContent className="flex items-start gap-3 p-4">
                  <span
                    className={`mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-full ${
                      item.done ? 'bg-electric/15 text-electric' : 'bg-foreground/10 text-coolgrey'
                    }`}
                  >
                    <Icon className="h-4 w-4" />
                  </span>

                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <p className="truncate text-sm font-medium text-foreground">{item.title}</p>
                      {item.done && <CheckCircle2 className="h-4 w-4 shrink-0 text-electric" />}
                    </div>
                    <p className="mt-0.5 text-xs text-coolgrey">{item.description}</p>
                  </div>

                  {item.done ? (
                    <span className="shrink-0 rounded-full bg-electric/15 px-2 py-0.5 text-xs text-electric">
                      Done
                    </span>
                  ) : (
                    <button
                      onClick={() => navigate(item.href)}
                      className="flex shrink-0 items-center gap-1 text-xs font-medium text-electric"
                    >
                      {item.cta}
                      <ArrowRight className="h-3 w-3" />
                    </button>
                  )}
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      <Button variant="outline" className="w-full" onClick={() => navigate('/')}>
        Go to the dashboard
      </Button>

      {!isLoading && !isError && data && !data.complete && (
        <p className="text-center text-xs text-coolgrey">
          You can do all of this later — the dashboard is ready when you are.
        </p>
      )}
    </div>
  );
};

export default SetupPage;
