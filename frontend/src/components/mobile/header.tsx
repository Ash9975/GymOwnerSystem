import React from 'react';
import { useAuth } from '@/hooks/useAuth';
import { ThemeToggle } from '@/components/theme-toggle';
import { gymDisplayName } from '@/lib/gymName';

/**
 * App header. Carries the safe-area top inset so nothing sits under the
 * notch/status bar when the dashboard is installed to a home screen, and
 * truncates instead of wrapping when the gym name runs long.
 */
export const MobileHeader: React.FC = () => {
  const { user } = useAuth();

  return (
    <header
      className="flex min-h-16 items-center gap-3 border-b border-edge bg-card px-4"
      style={{ paddingTop: 'env(safe-area-inset-top)' }}
    >
      <h2 className="min-w-0 flex-1 truncate text-lg font-semibold text-foreground">
        {gymDisplayName(user?.name)}
      </h2>

      <ThemeToggle />
    </header>
  );
};
