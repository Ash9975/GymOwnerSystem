import React from 'react';
import { Dumbbell } from 'lucide-react';

/**
 * Centred single-column shell — a phone held in one hand, never a desktop
 * grid.
 *
 * Shared by every page a *prospective or paying* member reaches without
 * signing in: the join form and the renewal page. Both are read one-handed,
 * at the front desk or on the way in, and both need the same masthead so the
 * member knows they are still in the same place.
 */
export const Shell: React.FC<{ children: React.ReactNode }> = ({ children }) => (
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

export default Shell;
