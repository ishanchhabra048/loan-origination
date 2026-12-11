import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import api from '../api/client';
import { displayDate } from './customerUtils';
import { loanError, loanStatus, loanStatuses, money } from './loanUtils';

export default function LoansPage() {
  const [loans, setLoans] = useState(null);
  const [product, setProduct] = useState('');
  const [status, setStatus] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    api.get('/api/loans', { signal })
      .then(({ data }) => { if (!signal.aborted) setLoans(data); })
      .catch((failure) => { if (!signal.aborted) setError(loanError(failure, 'Could not load loan applications.')); });
    return () => controller.abort();
  }, []);

  const products = [...new Set(loans?.map((loan) => loan.product))].sort();
  const matches = loans?.filter((loan) =>
    (!product || loan.product === product) && (!status || loan.status === status));

  return (
    <>
      <header className="customer-heading">
        <h1>Loan Applications</h1>
        <Link to="/loans/new" className="app-button customer-action button-primary">New Application</Link>
      </header>
      <section className="app-panel loan-panel">
        {error && <p className="error-message" role="alert">{error}</p>}
        {!loans && !error && <p role="status">Loading loan applications…</p>}
        {loans && (
          <>
            <div className="loan-filters">
              <div>
                <label htmlFor="loan-product-filter">Product</label>
                <select id="loan-product-filter" value={product} onChange={(event) => setProduct(event.target.value)}>
                  <option value="">All products</option>
                  {products.map((value) => <option key={value}>{value}</option>)}
                </select>
              </div>
              <div>
                <label htmlFor="loan-status-filter">Status</label>
                <select id="loan-status-filter" value={status} onChange={(event) => setStatus(event.target.value)}>
                  <option value="">All statuses</option>
                  {Object.entries(loanStatuses).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                </select>
              </div>
            </div>
            {matches.length === 0 ? <p className="muted">{loans.length ? 'No applications match the filters.' : 'No loan applications yet.'}</p> : (
              <div className="table-scroll" role="region" aria-label="Loan applications" tabIndex="0">
                <table className="loans-table record-table">
                  <thead><tr><th>Application</th><th>Customer ID</th><th>Product</th><th className="table-number">Requested amount</th><th className="table-number">Tenure</th><th>Status</th><th>Application date</th><th>Actions</th></tr></thead>
                  <tbody>
                    {matches.map((loan) => (
                      <tr key={loan.applicationId}>
                        <th scope="row" className="reference-text table-description">{loan.applicationNumber}</th>
                        <td>{loan.customerId}</td><td>{loan.product}</td><td className="table-number">{money(loan.requestedAmount)}</td>
                        <td className="table-number">{loan.tenureMonths} months</td>
                        <td><span className="status-label" data-status={loan.status}>{loanStatus(loan.status)}</span></td>
                        <td>{displayDate(loan.createdAt)}</td>
                        <td className="loan-links">
                          <Link to={'/loans/' + loan.applicationId} aria-label={'View application ' + loan.applicationNumber}>View</Link>
                          {loan.status === 'DRAFT' && <Link to={'/loans/' + loan.applicationId + '/edit'} aria-label={'Edit application ' + loan.applicationNumber}>Edit</Link>}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </>
        )}
      </section>
    </>
  );
}
