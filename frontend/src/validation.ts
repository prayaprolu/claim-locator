// Client-side checks give instant feedback; the API re-validates everything.
export const MAX_LENGTH = 200;
const ALLOWED = /^[\p{L}\p{M}0-9 ,./'#&()-]+$/u;

export function validateAddress(raw: string): string | null {
  const value = raw.trim();
  if (value.length === 0) return "Enter the street address where the incident happened.";
  if (value.length < 5) return "The address is too short.";
  if (value.length > MAX_LENGTH) return `The address must be at most ${MAX_LENGTH} characters.`;
  if (!ALLOWED.test(value)) return "Use letters, numbers, spaces and , . / ' - # & ( ) only.";
  if (!/[0-9]/.test(value)) return "Include the street number, for example ‘1 Queen Street’.";
  return null;
}
