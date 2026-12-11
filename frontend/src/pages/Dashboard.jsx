import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import api from '../api/client';
import { useAuth } from '../auth/AuthContext';

const statuses = {
  DRAFT: 'Draft',
  UNDER_REVIEW: 'Under review',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  DISBURSED: 'Disbursed',
  EXIT: 'Exited',
};

const currency = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

function readDisbursementRows(json) {
  // Keep the exact decimal from the JSON before JavaScript can round it.
  return JSON.parse(json, (key, value, context) => {
    if (key !== 'totalDisbursedAmount' || typeof value === 'string') return value;
    if (!context?.source) throw new Error('Exact decimal parsing is unavailable');
    return context.source;
  });
}

function formatDisbursedTotal(rows) {
  let totalPaise = 0n;
  for (const { totalDisbursedAmount } of rows) {
    if (!/^\d+(\.\d{1,2})?$/.test(totalDisbursedAmount)) {
      throw new Error('Invalid amount in disbursement report');
    }
    const [rupees, paise = ''] = totalDisbursedAmount.split('.');
    totalPaise += BigInt(rupees + paise.padEnd(2, '0'));
  }

  const rupees = totalPaise / 100n;
  const paise = String(totalPaise % 100n).padStart(2, '0');
  return currency.formatToParts(rupees)
    .map((part) => part.type === 'fraction' ? paise : part.value).join('');
}

export default function Dashboard() {
  const { employee } = useAuth();
  const isAdmin = employee.role === 'ADMIN';
  const [loans, setLoans] = useState(null);
  const [loanError, setLoanError] = useState(false);
  const [disbursedTotal, setDisbursedTotal] = useState(null);
  const [reportError, setReportError] = useState(false);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    setLoans(null);
    setLoanError(false);
    setDisbursedTotal(null);
    setReportError(false);

    api.get('/api/loans', { signal })
      .then(({ data }) => { if (!signal.aborted) setLoans(data); })
      .catch(() => { if (!signal.aborted) setLoanError(true); });

    if (isAdmin) {
      api.get('/api/reports/disbursements', {
        signal,
        params: { startDate: '1000-01-01', endDate: '9999-12-31', groupBy: 'monthly' },
        transformResponse: [readDisbursementRows],
      })
        .then(({ data }) => {
          if (!signal.aborted) setDisbursedTotal(formatDisbursedTotal(data));
        })
        .catch(() => { if (!signal.aborted) setReportError(true); });
    }

    return () => controller.abort();
  }, [isAdmin, attempt]);

  const counts = Object.keys(statuses).map((status) => ({
    status,
    count: loans?.filter((loan) => loan.status === status).length ?? 0,
  }));
  const cards = [
    { label: 'Total applications', value: loans?.length },
    { label: 'Under review', value: counts.find(({ status }) => status === 'UNDER_REVIEW').count },
    { label: 'Approved', value: counts.find(({ status }) => status === 'APPROVED').count },
  ];

  return (
    <>
      <div className="dashboard-heading">
        <h1>Dashboard</h1>
        <p className="muted">Welcome, {employee.name}.</p>
      </div>

      {(loanError || reportError) && (
        <div className="dashboard-error">
          <p role="alert">
            {loanError && 'Could not load loan applications. '}
            {reportError && 'Could not load the disbursement total.'}
          </p>
          <button type="button" className="app-button" onClick={() => setAttempt(attempt + 1)}>
            Retry
          </button>
        </div>
      )}

      {(!loans && !loanError) || (isAdmin && !disbursedTotal && !reportError) ? (
        <p className="muted" role="status">Loading dashboard data…</p>
      ) : null}

      <dl className="summary-grid">
        {cards.map(({ label, value }) => (
          <div className="app-panel summary-card" key={label}>
            <dt>{label}</dt>
            <dd>{loans ? value : '—'}</dd>
          </div>
        ))}
        {isAdmin && (
          <div className="app-panel summary-card summary-total">
            <dt>Total disbursed amount</dt>
            <dd>{disbursedTotal ?? '—'}</dd>
          </div>
        )}
      </dl>

      <div className="dashboard-detail">
        <section className="app-panel dashboard-panel">
          <h2>Application status</h2>
          {loans?.length > 0 ? (
            <ul className="status-list">
              {counts.map(({ status, count }) => (
                <li key={status} data-status={status}>
                  <div className="status-count"><span>{statuses[status]}</span><strong>{count}</strong></div>
                  {count > 0 && (
                    <div className="status-track" aria-hidden="true">
                      <div style={{ width: (count / loans.length * 100) + '%' }} />
                    </div>
                  )}
                </li>
              ))}
            </ul>
          ) : <p className="muted">{loans ? 'No applications yet.' : loanError ? 'Application counts are unavailable.' : 'Loading applications…'}</p>}
        </section>

        <section className="app-panel dashboard-panel">
          <div className="dashboard-section-heading">
            <h2>Recent loan applications</h2>
            <Link to="/loans">View all loans</Link>
          </div>
          {loans?.length > 0 ? (
            <div className="table-scroll" tabIndex="0" role="region" aria-label="Recent loan applications">
              <table className="loans-table dashboard-table">
                <thead>
                  <tr><th>Application</th><th>Product</th><th className="amount-column">Requested amount</th><th>Status</th></tr>
                </thead>
                <tbody>
                  {/* The loans API returns the newest application IDs first. */}
                  {loans.slice(0, 5).map((loan) => (
                    <tr key={loan.applicationId}>
                      <th scope="row" className="reference-text">
                        <Link to={'/loans/' + loan.applicationId}>{loan.applicationNumber}</Link>
                      </th>
                      <td className="loan-product">{loan.product.toLowerCase()}</td>
                      <td className="amount-column">{currency.format(loan.requestedAmount)}</td>
                      <td><span className="status-label" data-status={loan.status}>{statuses[loan.status]}</span></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : <p className="muted">{loans ? 'No recent applications.' : loanError ? 'Recent applications are unavailable.' : 'Loading applications…'}</p>}
        </section>
      </div>
    </>
  );
}
