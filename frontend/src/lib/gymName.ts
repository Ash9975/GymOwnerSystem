/**
 * The gym's name as the dashboard shows it.
 *
 * The backend does not expose the gym record to the frontend yet (the login
 * response carries the owner's name only), so the dashboard derives the label
 * from the owner and keeps one brand fallback everywhere. If a real gym name
 * endpoint ever lands, this is the single function to repoint.
 */
export function gymDisplayName(ownerName?: string | null): string {
  return ownerName ? `${ownerName}'s Gym` : 'IronPulse';
}
