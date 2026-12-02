export function isCustomerId(value) {
  return /^[0-9]{1,19}$/.test(value) && BigInt(value) > 0n && BigInt(value) <= 9223372036854775807n;
}

export function customerError(error, fallback) {
  const status = error.response?.status;
  if (status === 400) return error.response.data?.message || 'Check the information entered.';
  if (status === 403) return 'You do not have permission to perform this action.';
  if (status === 404) return 'Customer not found.';
  if (status === 409) return 'A customer with this mobile number already exists.';
  if (!status) return 'The customer service is unavailable. Please try again.';
  return fallback;
}

export function displayDate(value) {
  if (!value) return '—';
  // Preserve the calendar date sent by the API without a time zone conversion.
  const [year, month, day] = value.split('T')[0].split('-');
  return day + '/' + month + '/' + year;
}
