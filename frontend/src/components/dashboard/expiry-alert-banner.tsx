import React from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { AlertTriangle, ChevronRight, Loader2, Bell } from 'lucide-react';
import { memberAPI } from '@/services/api';
import { formatDate } from '@/lib/utils';

/**
 * The owner's expiry alert strip.
 *
 * Sits at the top of the dashboard because "who is about to lapse" is the one
 * thing an owner must not have to go looking for. Collapses to a single count
 * when there's nothing urgent, and disappears entirely when everyone is paid
 * up — an alert that is always on stops being an alert.
 */
export const ExpiryAlertBanner: React.FC = () => {
  const { data, isLoading } = useQuery({
    queryKey: ['expiring'],
    queryFn: () => memberAPI.getExpiring(7).then((r) => r.data),
    staleTime: 60 * 1000,
    refetchInterval: 5 * 60 * 1000,
  });

  if (isLoading) {
    return (
      <div className="flex items-center gap-2 rounded-lg border border-edge bg-surface px-4 py-3 text-sm text-coolgrey">
        <Loader2 className="h-4 w-4 animate-spin" /> Checking memberships…
      </div>
    );
  }

  if (!data || data.length === 0) {
    return (
      <div className="flex items-center gap-2 rounded-lg border border-electric/30 bg-electric/5 px-4 py-3 text-sm text-coolgrey">
        <Bell className="h-4 w-4 shrink-0 text-electric" />
        No memberships expiring in the next 7 days.
      </div>
    );
  }

  const expired = data.filter((m) => m.alreadyExpired);
  const upcoming = data.filter((m) => !m.alreadyExpired);
  const today = upcoming.filter((m) => m.daysRemaining <= 1);

  const headline =
    expired.length > 0
      ? `${expired.length} expired · ${upcoming.length} expiring soon`
      : today.length > 0
        ? `${today.length} expiring today or tomorrow`
        : `${upcoming.length} expiring in the next 7 days`;

  const urgent = expired.length > 0 || today.length > 0;

  return (
    <div
      className={`overflow-hidden rounded-lg border ${
        urgent ? 'border-warning/50 bg-warning/10' : 'border-edge bg-surface'
      }`}
    >
      <Link
        to="/members"
        className="flex items-center gap-3 px-4 py-3 transition-colors active:bg-foreground/5"
      >
        <AlertTriangle
          className={`h-5 w-5 shrink-0 ${urgent ? 'text-warning' : 'text-coolgrey'}`}
        />
        <span className="min-w-0 flex-1">
          <span className="block truncate text-sm font-medium text-foreground">{headline}</span>
          <span className="block truncate text-xs text-coolgrey">
            Tap to review and renew
          </span>
        </span>
        <ChevronRight className="h-5 w-5 shrink-0 text-coolgrey" />
      </Link>

      {/* First few names, so the owner sees the actual people without navigating */}
      <div className="divide-y divide-edge border-t border-edge/60">
        {data.slice(0, 3).map((m) => (
          <div key={m.id} className="flex items-center gap-3 px-4 py-2.5">
            <span className="min-w-0 flex-1 truncate text-sm text-foreground">{m.fullName}</span>
            <span className="shrink-0 text-xs text-coolgrey">
              {m.alreadyExpired
                ? 'Expired'
                : m.daysRemaining <= 0
                  ? 'Today'
                  : `${m.daysRemaining}d`}
            </span>
            <span className="hidden shrink-0 text-xs text-coolgrey sm:block">
              {m.expiryDate ? formatDate(m.expiryDate) : ''}
            </span>
          </div>
        ))}
        {data.length > 3 && (
          <div className="px-4 py-2 text-center text-xs text-coolgrey">
            +{data.length - 3} more
          </div>
        )}
      </div>
    </div>
  );
};

