import api from './api';
import type { AuthResponse } from '../types';

/**
 * Invite-only onboarding: an admin hands out accounts, an owner activates
 * one with the link they were sent. Kept out of api.ts on purpose — that
 * file is the member/dashboard API, and these are two different contracts
 * (one needs a platform admin, the other is deliberately public).
 */

/** One invite as the list shows it. The token exists only in the create response. */
export interface InviteRow {
  id: string;
  email: string;
  ownerName: string;
  phoneNumber: string | null;
  gymName: string;
  status: 'PENDING' | 'ACCEPTED' | 'EXPIRED' | 'REVOKED';
  expiresAt: string;
  createdAt: string;
}

/** Create's answer: the invite plus the one-time link to hand to the owner. */
export interface InviteCreated {
  invite: InviteRow;
  setupUrl: string;
}

/** What the public setup page shows before a password is chosen. */
export interface InvitePreview {
  email: string;
  gymName: string;
}

/** The four things a new gym still needs, answered live from its own rows. */
export interface SetupChecklist {
  planCount: number;
  plansConfigured: boolean;
  razorpayConfigured: boolean;
  pinConfigured: boolean;
  qrSigningConfigured: boolean;
  complete: boolean;
}

export const inviteAPI = {
  /** Creates the gym, its invited owner and the one-time setup link. */
  create: (data: { ownerName: string; email: string; phoneNumber: string; gymName: string }) =>
    api.post<InviteCreated>('/admin/invites', data),
  list: () => api.get<InviteRow[]>('/admin/invites'),
  revoke: (id: string) => api.delete<void>(`/admin/invites/${id}`),
  /** Public: whose invite is this? Generic 400 for any dead token. */
  preview: (token: string) => api.get<InvitePreview>(`/public/invites/${token}`),
  /** Public: choose the password; the account activates and a session comes back. */
  accept: (token: string, password: string) =>
    api.post<AuthResponse>(`/public/invites/${token}/accept`, { password }),
};

export const setupAPI = {
  checklist: () => api.get<SetupChecklist>('/setup/checklist'),
};
