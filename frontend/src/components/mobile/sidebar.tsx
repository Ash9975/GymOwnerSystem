import React from 'react';
import { NavLink } from 'react-router-dom';
import {
  Dumbbell,
  Users,
  CreditCard,
  BarChart3,
  Settings,
  QrCode,
  LogOut,
} from 'lucide-react';
import { useAuth } from '@/hooks/useAuth';

const navigation = [
  { name: 'Dashboard', href: '/', icon: Dumbbell },
  { name: 'Members', href: '/members', icon: Users },
  { name: 'Payments', href: '/payments', icon: CreditCard },
  { name: 'Plans', href: '/plans', icon: BarChart3 },
  { name: 'My Gym QR', href: '/scan', icon: QrCode },
  { name: 'Settings', href: '/settings', icon: Settings },
];

/**
 * Desktop rail. The bottom tab bar is hidden from `lg` up, so this is the only
 * navigation — and the only place to sign out — once the window is wide.
 */
export const MobileSidebar: React.FC = () => {
  const { logout } = useAuth();

  return (
    <div className="hidden lg:flex w-64 flex-col bg-card border-r border-edge">
      <div className="flex h-16 items-center px-4">
        <div className="flex items-center gap-2">
          <div className="h-8 w-8 rounded-lg bg-electric flex items-center justify-center">
            <Dumbbell className="h-5 w-5 text-charcoal" />
          </div>
          <span className="font-display text-lg font-bold uppercase tracking-widest text-foreground">
            IronPulse
          </span>
        </div>
      </div>

      <div className="flex-1 overflow-y-auto py-4 px-4">
        <nav className="space-y-1">
          {navigation.map((item) => {
            const Icon = item.icon;
            return (
              <NavLink
                key={item.name}
                to={item.href}
                className={({ isActive }) =>
                  `flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors ${
                    isActive
                      ? 'bg-electric/15 text-electric'
                      : 'text-coolgrey hover:bg-foreground/5 hover:text-foreground'
                  }`
                }
              >
                <Icon className="h-5 w-5" />
                {item.name}
              </NavLink>
            );
          })}
        </nav>
      </div>

      <div className="border-t border-edge p-4">
        <button
          onClick={logout}
          className="flex w-full items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium text-coolgrey transition-colors hover:bg-foreground/5 hover:text-foreground"
        >
          <LogOut className="h-5 w-5" />
          Log out
        </button>
      </div>
    </div>
  );
};
