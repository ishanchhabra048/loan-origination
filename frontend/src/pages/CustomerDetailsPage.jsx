import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import api from '../api/client';
import { customerError, displayDate, isCustomerId } from './customerUtils';

const currency = new Intl.NumberFormat('en-IN', {
  style: 'currency', currency: 'INR', minimumFractionDigits: 2, maximumFractionDigits: 2,
});

export default function CustomerDetailsPage() {
  const { id } = useParams();
  // Reset the view when the route changes to a different customer.
  return <CustomerDetails key={id} id={id} />;
}

function CustomerDetails({ id }) {
  const validId = isCustomerId(id);
  const [customer, setCustomer] = useState(null);
  const [loans, setLoans] = useState(null);
  const [detailsError, setDetailsError] = useState('');
  const [loansError, setLoansError] = useState('');

  useEffect(() => {
    if (!validId) return;
    const controller = new AbortController();
    const { signal } = controller;

    async function loadCustomer() {
      try {
        const { data } = await api.get('/api/customers/' + id, { signal });
        if (signal.aborted) return;
        setCustomer(data);
      } catch (error) {
        if (!signal.aborted) setDetailsError(customerError(error, 'Could not load customer details.'));
        return;
      }
      try {
        const { data } = await api.get('/api/loans/customer/' + id, { signal });
        if (!signal.aborted) setLoans(data);
      } catch (error) {
        if (!signal.aborted) setLoansError(customerError(error, 'Could not load the loan applications.'));
      }
    }

    loadCustomer();
    return () => controller.abort();
  }, [id, validId]);

  return (
    <>
      <header className="customer-heading">
        <h1>Customer details</h1>
        <div className="customer-actions">
          {customer && <Link className="app-button customer-action button-primary" to={'/loans/new?customerId=' + customer.customerId}>New loan application</Link>}
          <Link to="/customers">Back to customer search</Link>
        </div>
      </header>
      <section className="app-panel customer-panel">
        {!validId && <p className="error-message" role="alert">Invalid customer ID.</p>}
        {detailsError && <p className="error-message" role="alert">{detailsError}</p>}
        {validId && !customer && !detailsError && <p role="status">Loading customer details…</p>}
        {customer && (
          <>
            <h2>{customer.name}</h2>
            <dl className="customer-details">
              <div><dt>Customer ID</dt><dd>{customer.customerId}</dd></div>
              <div><dt>Date of birth</dt><dd>{displayDate(customer.dateOfBirth)}</dd></div>
              <div><dt>Mobile number</dt><dd>{customer.mobile}</dd></div>
              {customer.createdAt && <div><dt>Created date</dt><dd>{displayDate(customer.createdAt)}</dd></div>}
            </dl>
            <div className="detail-group">
              <h3>Address and KYC</h3>
              <dl className="customer-details">
                <div><dt>Address</dt><dd>{customer.address || '—'}</dd></div>
                <div><dt>KYC details</dt><dd>{customer.kycDetails || '—'}</dd></div>
              </dl>
            </div>
          </>
        )}
      </section>
      {customer && (
        <section className="app-panel customer-panel">
          <h2>Loan applications</h2>
          {loansError && <p className="error-message" role="alert">{loansError}</p>}
          {!loans && !loansError && <p role="status">Loading loan applications…</p>}
          {loans?.length === 0 && <p className="muted">This customer has no loan applications.</p>}
          {loans?.length > 0 && (
            <div className="table-scroll" tabIndex="0" role="region" aria-label="Customer loan applications">
              <table className="loans-table record-table">
                <thead>
                  <tr><th scope="col">Application</th><th scope="col">Product</th><th scope="col" className="table-number">Requested amount</th><th scope="col">Status</th><th scope="col">Submitted or created</th></tr>
                </thead>
                <tbody>
                  {loans.map((loan) => (
                    <tr key={loan.applicationId}>
                      <th scope="row" className="reference-text table-description"><Link to={'/loans/' + loan.applicationId}>{loan.applicationNumber}</Link></th>
                      <td className="loan-product">{loan.product.toLowerCase()}</td>
                      <td className="table-number">{currency.format(loan.requestedAmount)}</td>
                      <td><span className="status-label customer-loan-status" data-status={loan.status}>{loan.status.replaceAll('_', ' ').toLowerCase()}</span></td>
                      <td>{displayDate(loan.submittedAt || loan.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}
    </>
  );
}
