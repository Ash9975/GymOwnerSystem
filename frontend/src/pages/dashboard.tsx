import React from 'react';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Users, CreditCard, TrendingUp, Calendar, Loader2, Wallet, CalendarClock } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { dashboardAPI } from '@/services/api';
import { formatCurrency, formatDate } from '@/lib/utils';
import type { RecentPayment } from '@/types';
import { ExpiryAlertBanner } from '@/components/dashboard/expiry-alert-banner';

const methodLabels: Record<RecentPayment['paymentMethod'], string> = {
  CASH: 'Cash',
  RAZORPAY: 'Online',
  ONLINE_TRANSFER: 'Transfer',
};

const statusStyles: Record<RecentPayment['paymentStatus'], string> = {
  COMPLETED: 'bg-electric/15 text-electric',
  PENDING: 'bg-warning/15 text-warning',
  FAILED: 'bg-destructive/15 text-destructive',
  REFUNDED: 'bg-foreground/10 text-coolgrey',
};

export const DashboardPage: React.FC = () => {
  const { data: stats, isLoading, isError, refetch } = useQuery({
    queryKey: ['dashboard-stats'],
    queryFn: () => dashboardAPI.getStats().then((res) => res.data),
    staleTime: 5 * 60 * 1000,
    refetchInterval: 60000,
  });

  return (
    <div className="space-y-4">
      <h2 className="text-xl font-bold text-foreground">Dashboard</h2>

      {/* Expiry alerts — the owner's "who is about to lapse" strip */}
      <ExpiryAlertBanner />

      {isLoading ? (
        <div className="flex items-center gap-2 rounded-xl border border-edge bg-surface p-6 text-sm text-coolgrey">
          <Loader2 className="h-4 w-4 animate-spin" /> Loading stats…
        </div>
      ) : isError || !stats ? (
        <div className="rounded-xl border border-destructive/40 bg-destructive/10 p-6 text-center text-sm text-destructive">
          Couldn't load your numbers.{' '}
          <button onClick={() => refetch()} className="underline">
            Retry
          </button>
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {/* Six tiles, two rows of three on desktop: the two the automation
              flow lives on — what came in today and who is about to lapse —
              sit first, where the eye lands. */}
          <StatCard
            icon={Wallet}
            title="Collected today"
            value={formatCurrency(stats.todayRevenue)}
            subtitle="since midnight"
          />

          <StatCard
            icon={TrendingUp}
            title="Revenue"
            value={formatCurrency(stats.monthlyRevenue)}
            subtitle="this month"
          />

          <StatCard
            icon={CalendarClock}
            title="Expiring"
            value={stats.expiringThisWeek}
            subtitle="in the next 7 days"
          />

          <StatCard icon={Users} title="Members" value={stats.totalActiveMembers} />

          <StatCard
            icon={CreditCard}
            title="Pending"
            value={formatCurrency(stats.totalPendingAmount)}
            subtitle={`(${stats.membersWithPendingFees} members)`}
          />

          <StatCard icon={Calendar} title="New" value={stats.newMembers} subtitle="this month" />
        </div>
      )}

      {/* What actually came in — a join paid for online lands here the moment
          Razorpay confirms it, before the owner has approved anything. */}
      {stats?.recentPayments && stats.recentPayments.length > 0 && (
        <RecentPayments payments={stats.recentPayments} />
      )}
    </div>
  );
};

const RecentPayments: React.FC<{ payments: RecentPayment[] }> = ({ payments }) => (
  <Card>
    <CardHeader className="pb-2">
      <CardTitle className="text-foreground">Recent payments</CardTitle>
    </CardHeader>
    <CardContent className="p-0">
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
    </CardContent>
  </Card>
);

interface StatCardProps {
  icon: React.ElementType;
  title: string;
  value: string | number;
  subtitle?: string;
}

const StatCard: React.FC<StatCardProps> = ({ icon: Icon, title, value, subtitle }) => {
  return (
    <Card>
      {/* p-4 rather than the default p-6: four stacked cards at 24px
          padding eat a phone screen before the numbers show. */}
      <CardHeader className="flex flex-row items-center gap-3 p-4 pb-2">
        <div className="rounded-full bg-electric/15 p-2">
          <Icon className="h-4 w-4 text-electric" />
        </div>
        <div className="min-w-0">
          <h4 className="text-xs text-coolgrey">{title}</h4>
          <CardTitle className="truncate text-lg font-bold">{value}</CardTitle>
        </div>
      </CardHeader>
      {subtitle && (
        <CardContent>
          <p className="text-xs text-coolgrey">{subtitle}</p>
        </CardContent>
      )}
    </Card>
  );
};
