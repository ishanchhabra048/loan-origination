import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import api from '../api/client';
import { loanError, loanStatus, money, timestamp } from './loanUtils';

export default function LoanQueuePage({ creditReview = false }) {
  const [loans, setLoans] = useState(null);
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    api.get('/api/loans', { signal })
      .then(({ data }) => { if (!signal.aborted) setLoans(data); })
      .catch((failure) => { if (!signal.aborted) setError(loanError(failure, 'Could not load applications.')); });
    return () => controller.abort();
  }, [revision]);

  function refresh() {
    setLoans(null);
    setError('');
    setRevision(revision + 1);
  }

  return (
    <>
      <header className="customer-heading">
        <h1>{creditReview ? 'Credit Review' : 'Disbursements'}</h1>
        <button type="button" className="app-button" onClick={refresh} disabled={!loans && !error}>Refresh queue</button>
      </header>
      {error && <p role="alert" className="error-message">{error}</p>}
      {!loans && !error && <p role="status">Loading applications…</p>}
      {loans && (creditReview ? (
        <QueueTable title="Under review" creditReview loans={loans.filter((loan) => loan.status === 'UNDER_REVIEW')} />
      ) : (
        <>
          <QueueTable title="Ready for disbursement" loans={loans.filter((loan) => loan.status === 'APPROVED')} />
          <QueueTable title="Completed disbursements" loans={loans.filter((loan) => ['DISBURSED', 'EXIT'].includes(loan.status))} />
        </>
      ))}
    </>
  );
}

function QueueTable({ title, loans, creditReview = false }) {
  return (
    <section className="app-panel loan-panel">
      <h2>{title}</h2>
      {loans.length === 0 ? <p className="muted">No applications in this queue.</p> : (
        <div className="table-scroll" role="region" aria-label={title} tabIndex="0">
          <table className="loans-table record-table">
            <thead>
              <tr>
                <th>Application</th><th>Customer ID</th><th>Product</th>
                {creditReview && <th>Branch</th>}
                <th className="table-number">{creditReview ? 'Requested amount' : 'Approved amount'}</th>
                {creditReview && <><th className="table-number">Proposed EMI</th><th className="table-number">FOIR</th><th>Submitted</th></>}
                <th>Status</th><th>Action</th>
              </tr>
            </thead>
            <tbody>
              {loans.map((loan) => (
                <tr key={loan.applicationId}>
                  <th scope="row" className="reference-text table-description">{loan.applicationNumber}</th>
                  <td>{loan.customerId}</td><td>{loan.product}</td>
                  {creditReview && <td className="table-description">{loan.branchName} ({loan.branchCode})</td>}
                  <td className="table-number">{money(loan.requestedAmount)}</td>
                  {creditReview && (
                    <><td className="table-number">{money(loan.proposedEmi)}</td>
                      <td className="table-number">{loan.foirPercentage == null ? '—' : Number(loan.foirPercentage).toFixed(2) + '%'}</td>
                      <td>{timestamp(loan.submittedAt)}</td></>
                  )}
                  <td><span className="status-label" data-status={loan.status}>{loanStatus(loan.status)}</span></td>
                  <td><Link to={'/loans/' + loan.applicationId}>
                    {creditReview ? 'Review' : loan.status === 'APPROVED' ? 'View to disburse' : 'View'}
                  </Link></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
