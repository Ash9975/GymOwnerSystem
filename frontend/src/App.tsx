import React from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import { LoadingSpinner } from '@/components/ui/loading-spinner';

// Pages
import { LoginPage } from '@pages/login';
import { DashboardPage } from '@pages/dashboard';
import { MembersPage } from '@pages/members';
import { PaymentsPage } from '@pages/payments';
import { PlansPage } from '@pages/plans';
import { SettingsPage } from '@pages/settings';
import { MorePage } from '@pages/more';
// Public: reached by scanning the printed QR, so it must not sit inside the
// owner shell or behind ProtectedRoute.
import { RegisterPage } from '@pages/register';
// Renewal page behind the link in an expiry reminder — also public, also
// reached with no account, only the token in the member's WhatsApp.
import { PayPage } from '@pages/pay';
// Owner screen that prints the code the register page above is reached with.
import { ScanPage } from '@pages/scan';
// Public: the one-time link an invited owner opens to choose a password.
import { ActivatePage } from '@pages/activate';
// Owner screens: the post-invite setup checklist, and the admin's invite desk.
import { SetupPage } from '@pages/setup';
import { InvitesPage } from '@pages/invites';

// Components
import { MobileSidebar } from '@/components/mobile/sidebar';
import { MobileHeader } from '@/components/mobile/header';
import { MobileBottomNav } from '@/components/mobile/bottom-nav';

interface ProtectedRoute {
  children: React.ReactNode;
}

const ProtectedRoute: React.FC<ProtectedRoute> = ({ children }) => {
  const { isAuthenticated, isLoading } = useAuth();

  if (isLoading) {
    return <LoadingSpinner />;
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  return <>{children}</>;
};

/** Owner shell: sidebar + header + bottom nav wrapping every signed-in page. */
const OwnerShell: React.FC = () => (
  <div className="flex h-dvh bg-background">
    <MobileSidebar />

    <div className="flex flex-col flex-1 overflow-hidden">
      <MobileHeader />

      {/* pb clears the fixed bottom nav + the phone's home indicator; the
          sidebar carries navigation from lg up, so the inset ends there.
          NOTE: the underscores in the arbitrary value become spaces — CSS
          calc() rejects `5.5rem+env(...)` without them, and the declaration
          used to be dropped silently, scrolling content under the nav. */}
      <main className="flex-1 overflow-y-auto overscroll-y-contain px-4 pb-[calc(5.5rem_+_env(safe-area-inset-bottom))] pt-4 lg:pb-6">
        <Routes>
          <Route path="/" element={<DashboardPage />} />
          <Route path="/members" element={<MembersPage />} />
          <Route path="/payments" element={<PaymentsPage />} />
          <Route path="/plans" element={<PlansPage />} />
          <Route path="/settings" element={<SettingsPage />} />
          <Route path="/more" element={<MorePage />} />
          {/* Path kept as /scan so existing links, bookmarks and the PWA
              shortcut keep working; the page itself is "My Gym QR". */}
          <Route path="/scan" element={<ScanPage />} />
          {/* New-owner checklist: where an accepted invite lands. */}
          <Route path="/setup" element={<SetupPage />} />
          {/* Handing out accounts is the platform admin's alone. */}
          <Route
            path="/invites"
            element={
              <AdminRoute>
                <InvitesPage />
              </AdminRoute>
            }
          />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>

      <MobileBottomNav />
    </div>
  </div>
);

/**
 * Platform-admin-only screen. A non-admin owner is sent to the dashboard
 * rather than shown a 403 page — there is nothing on it for them, and the
 * API refuses their calls anyway.
 */
const AdminRoute: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const { user, isLoading } = useAuth();

  if (isLoading) {
    return <LoadingSpinner />;
  }

  return user?.isPlatformAdmin ? <>{children}</> : <Navigate to="/" replace />;
};

export const App: React.FC = () => {
  return (
    <Routes>
      {/* Public routes — no auth, no owner chrome */}
      <Route path="/login" element={<LoginPage />} />
      {/* QR landing page for prospective members */}
      <Route path="/register" element={<RegisterPage />} />
      {/* Member renewal, opened from the expiry reminder's payment link */}
      <Route path="/pay/:token" element={<PayPage />} />
      {/* Invited owner choosing a password from their one-time link */}
      <Route path="/activate/:token" element={<ActivatePage />} />

      {/* Everything else requires the owner to be signed in */}
      <Route
        path="/*"
        element={
          <ProtectedRoute>
            <OwnerShell />
          </ProtectedRoute>
        }
      />
    </Routes>
  );
};

export default App;
