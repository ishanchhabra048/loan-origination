import { useState } from 'react';
import { Link } from 'react-router-dom';
import api from '../api/client';
import { customerError } from './customerUtils';

function today() {
  const date = new Date();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return date.getFullYear() + '-' + month + '-' + day;
}

export default function CreateCustomerPage() {
  const [form, setForm] = useState({ name: '', dateOfBirth: '', mobile: '', address: '', kycDetails: '' });
  const [saving, setSaving] = useState(false);
  const [customerId, setCustomerId] = useState(null);
  const [errorMessage, setErrorMessage] = useState('');

  function updateField(event) {
    const { name, value } = event.target;
    setForm({ ...form, [name]: value });
  }

  async function save(event) {
    event.preventDefault();
    if (saving) return;
    setErrorMessage('');
    const customer = {
      name: form.name.trim(),
      dateOfBirth: form.dateOfBirth,
      mobile: form.mobile.trim(),
      address: form.address.trim(),
      kycDetails: form.kycDetails.trim(),
    };

    if (!customer.name || !customer.dateOfBirth || !customer.address || !customer.kycDetails) {
      setErrorMessage('Complete all customer fields.');
      return;
    }
    if (!/^[0-9]{10}$/.test(customer.mobile)) {
      setErrorMessage('Enter a 10-digit mobile number.');
      return;
    }
    if (customer.dateOfBirth.length > 10 || customer.dateOfBirth > today()) {
      setErrorMessage('Date of birth cannot be in the future.');
      return;
    }

    setSaving(true);
    try {
      const { data } = await api.post('/api/customers', customer);
      setCustomerId(data.customerId);
    } catch (error) {
      setErrorMessage(customerError(error, 'Could not register the customer. Please try again.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <section className="app-panel customer-panel">
      <h1>New Customer</h1>
      {customerId !== null ? (
        <>
          <p className="customer-success" role="status">Customer registered successfully. Customer ID <strong>{customerId}</strong>.</p>
          <div className="customer-actions">
            <Link className="app-button customer-action" to={'/customers/' + customerId}>View customer details</Link>
            <Link to="/customers">Return to customer search</Link>
          </div>
        </>
      ) : (
        <form className="customer-form" onSubmit={save} noValidate>
          {errorMessage && <p className="error-message" role="alert">{errorMessage}</p>}
          <p className="muted form-note">All fields are required.</p>
          <fieldset className="form-group">
            <legend>Personal and contact information</legend>
            <div className="form-grid">
              <div className="form-wide">
                <label htmlFor="customer-name">Full name</label>
                <input id="customer-name" name="name" value={form.name} onChange={updateField} maxLength={100} required />
              </div>
              <div>
                <label htmlFor="customer-dob">Date of birth</label>
                <input id="customer-dob" name="dateOfBirth" type="date" value={form.dateOfBirth}
                  onChange={updateField} max={today()} required />
              </div>
              <div>
                <label htmlFor="customer-mobile">Mobile number</label>
                <input id="customer-mobile" name="mobile" type="tel" inputMode="numeric" value={form.mobile}
                  onChange={updateField} aria-describedby="customer-mobile-hint" required />
                <small id="customer-mobile-hint" className="muted">Enter 10 digits.</small>
              </div>
            </div>
          </fieldset>
          <fieldset className="form-group">
            <legend>Address and KYC</legend>
            <div className="form-grid">
              <div>
                <label htmlFor="customer-address">Address</label>
                <textarea id="customer-address" name="address" value={form.address} onChange={updateField} maxLength={255} required />
              </div>
              <div>
                <label htmlFor="customer-kyc">KYC details</label>
                <textarea id="customer-kyc" name="kycDetails" value={form.kycDetails} onChange={updateField} maxLength={255} required />
              </div>
            </div>
          </fieldset>
          <div className="customer-actions">
            <button type="submit" className="app-button customer-action button-primary" disabled={saving}>
              {saving ? 'Saving…' : 'Save customer'}
            </button>
            <Link to="/customers">Cancel</Link>
          </div>
        </form>
      )}
    </section>
  );
}
