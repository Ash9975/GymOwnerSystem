import React from 'react';
import { useNavigate } from 'react-router-dom';
import {
  BarChart3,
  Settings,
  LogOut,
  ChevronRight,
  UserPlus,
} from 'lucide-react';
import { Card, CardContent } from '@/components/ui/card';
import { useAuth } from '@/hooks/useAuth';

/**
 * "More" tab — the destinations that don't justify a permanent slot in the
 * five-slot bottom bar. Reachable from the phone nav; desktop users get these
 * directly in the sidebar.
 *
 * Handing out accounts is only offered to the platform admin: everyone else
 * would meet a 403 on the first call, so the link is not shown at all.
 */
export const MorePage: React.FC = () => {
  const navigate = useNavigate();
  const { logout, user } = useAuth();

  const links = [
    { name: 'Memberships', description: 'Plans and pricing', href: '/plans', icon: BarChart3 },
    ...(user?.isPlatformAdmin
      ? [
          {
            name: 'Invite gym owners',
            description: 'Open accounts for new gyms',
            href: '/invites',
            icon: UserPlus,
          },
        ]
      : []),
    { name: 'Settings', description: 'Gym details, WhatsApp provider', href: '/settings', icon: Settings },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h2 className="text-xl font-bold text-foreground">More</h2>
        <p className="text-xs text-coolgrey">{user?.email}</p>
      </div>
      <Card>
        <CardContent className="divide-y divide-edge p-0">
          {links.map((link) => {
            const Icon = link.icon;
            return (
              <button
                key={link.href}
                onClick={() => navigate(link.href)}
                className="flex w-full items-center gap-3 px-4 py-4 text-left transition-colors active:bg-foreground/5"
              >
                <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-electric/15">
                  <Icon className="h-5 w-5 text-electric" />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium text-foreground">
                    {link.name}
                  </span>
                  <span className="block truncate text-xs text-coolgrey">
                    {link.description}
                  </span>
                </span>
                <ChevronRight className="h-5 w-5 shrink-0 text-coolgrey" />
              </button>
            );
          })}

          <button
            onClick={logout}
            className="flex w-full items-center gap-3 px-4 py-4 text-left text-destructive transition-colors active:bg-foreground/5"
          >
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-destructive/15">
              <LogOut className="h-5 w-5" />
            </span>
            <span className="text-sm font-medium">Log out</span>
          </button>
        </CardContent>
      </Card>
    </div>
  );
};
