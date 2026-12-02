import { displayDate } from './customerUtils';

export const loanStatuses = {
  DRAFT: 'Draft', UNDER_REVIEW: 'Under review', APPROVED: 'Approved',
  REJECTED: 'Rejected', DISBURSED: 'Disbursed', EXIT: 'Exited',
};

const inr = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' });

export function money(value) {
  return value == null ? '—' : inr.format(value);
}

export function loanStatus(value) {
  return loanStatuses[value] ?? value ?? '—';
}

export function timestamp(value) {
  return value ? displayDate(value) + ' ' + value.slice(11, 19) : '—';
}

export function loanError(error, fallback, notFound = 'Loan application not found.') {
  const status = error.response?.status;
  if (status === 400 || status === 409) return error.response.data?.message || fallback;
  if (status === 403) return 'You do not have permission to perform this action.';
  if (status === 404) return notFound;
  if (!status) return 'The service is unavailable. Please try again.';
  return fallback;
}
