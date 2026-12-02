import { useEffect, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import api from '../api/client';
import { isCustomerId } from './customerUtils';
import { loanError, loanStatus, money, timestamp } from './loanUtils';

export default function LoanDetailsPage() {
  const { id } = useParams();
  const { state } = useLocation();
  return <LoanDetails key={id} id={id} initialNotice={state?.notice} />;
}

function LoanDetails({ id, initialNotice }) {
  const [loan, setLoan] = useState(null);
  const [customer, setCustomer] = useState(null);
  const [history, setHistory] = useState(null);
  const [error, setError] = useState('');
  const [customerError, setCustomerError] = useState('');
  const [historyError, setHistoryError] = useState('');
  const [submitError, setSubmitError] = useState('');
  const [notice, setNotice] = useState(initialNotice);
  const [confirming, setConfirming] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    if (!isCustomerId(id)) { setError('Invalid application ID.'); return; }
    const controller = new AbortController();
    const { signal } = controller;
    setError('');
    setHistoryError('');

    async function load() {
      try {
        const { data } = await api.get('/api/loans/' + id, { signal });
        if (signal.aborted) return;
        setLoan(data);

        api.get('/api/customers/' + data.customerId, { signal })
          .then(({ data: record }) => {
            if (!signal.aborted) { setCustomer(record); setCustomerError(''); }
          })
          .catch((failure) => {
            if (!signal.aborted) setCustomerError(loanError(failure, 'Could not load the customer.', 'Customer not found.'));
          });

        api.get('/api/loans/' + id + '/history', { signal })
          .then(({ data: records }) => { if (!signal.aborted) setHistory(records); })
          .catch((failure) => {
            if (!signal.aborted) setHistoryError(loanError(failure, 'Could not load application history.'));
          });
      } catch (failure) {
        if (!signal.aborted) setError(loanError(failure, 'Could not load the application.'));
      }
    }

    load();
    return () => controller.abort();
  }, [id, revision]);

  async function submit() {
    if (submitting || loan?.status !== 'DRAFT') return;
    setSubmitting(true);
    setSubmitError('');
    setNotice('');
    try {
      // The signed-in employee is recorded by the backend. There is no request body.
      const { data } = await api.post('/api/loans/' + id + '/submit');
      setLoan(data);
      setNotice(data.eligible
        ? 'Application submitted and moved to Under review.'
        : 'Assessment complete. The application was rejected by eligibility checks.');
      setHistory(null);
      setRevision(revision + 1);
    } catch (failure) {
      setSubmitError(loanError(failure, 'Could not submit the application. Refresh to confirm its current status.'));
      if (failure.response?.status === 409) setRevision(revision + 1);
    } finally {
      setSubmitting(false);
      setConfirming(false);
    }
  }

  const reasons = loan?.eligibilityReasons?.split('\n').filter(Boolean) ?? [];

  return (
    <>
      <header className="customer-heading">
        <h1>Application details</h1>
        <Link to="/loans">Back to loan applications</Link>
      </header>
      {error && <p role="alert" className="error-message">{error}</p>}
      {!loan && !error && <p role="status">Loading application…</p>}
      {notice && <p className="customer-success" role="status">{notice}</p>}
      {submitError && <p className="error-message" role="alert">{submitError}</p>}
      {loan && (
        <>
          <section className="app-panel loan-panel">
            <div className="customer-heading">
              <h2>{loan.applicationNumber}</h2>
              <span className="status-label" data-status={loan.status}>{loanStatus(loan.status)}</span>
            </div>
            <dl className="customer-details">
              <div><dt>Customer</dt><dd><Link to={'/customers/' + loan.customerId}>{customer?.name ?? ('Customer ' + loan.customerId)}</Link></dd></div>
              <div><dt>Customer ID</dt><dd>{loan.customerId}</dd></div>
              <div><dt>Product</dt><dd>{loan.product}</dd></div>
              <div><dt>Branch</dt><dd>{loan.branchName} ({loan.branchCode})</dd></div>
              <div><dt>Requested amount</dt><dd>{money(loan.requestedAmount)}</dd></div>
              <div><dt>Tenure</dt><dd>{loan.tenureMonths} months</dd></div>
              <div><dt>Monthly net income</dt><dd>{money(loan.monthlyIncome)}</dd></div>
              <div><dt>Existing monthly obligations</dt><dd>{money(loan.existingMonthlyObligations)}</dd></div>
              <div><dt>Has co-borrower</dt><dd>{loan.hasCoBorrower ? 'Yes' : 'No'}</dd></div>
              <div><dt>Annual interest rate</dt><dd>{loan.annualInterestRate == null ? '—' : loan.annualInterestRate + '%'}</dd></div>
              <div><dt>Created</dt><dd>{timestamp(loan.createdAt)}</dd></div>
              <div><dt>Submitted</dt><dd>{timestamp(loan.submittedAt)}</dd></div>
              {loan.decidedAt && <div><dt>Credit decision at</dt><dd>{timestamp(loan.decidedAt)}</dd></div>}
              {loan.reviewerCode && <div><dt>Reviewer</dt><dd>{loan.reviewerCode}</dd></div>}
              {loan.decisionReason && <div><dt>Decision remarks</dt><dd>{loan.decisionReason}</dd></div>}
            </dl>
            {customerError && <p className="muted">{customerError}</p>}
            {loan.status === 'DRAFT' && !error && (
              <div className="loan-submit">
                {confirming ? (
                  <>
                    <p>Submit this draft for eligibility assessment? You cannot edit it after submission.</p>
                    <div className="customer-actions">
                      <button type="button" className="app-button" disabled={submitting} onClick={submit}>
                        {submitting ? 'Submitting…' : 'Confirm submission'}
                      </button>
                      <button type="button" className="app-button" disabled={submitting} onClick={() => setConfirming(false)}>Cancel</button>
                    </div>
                  </>
                ) : (
                  <div className="customer-actions">
                    <Link className="app-button customer-action" to={'/loans/' + id + '/edit'}>Edit draft</Link>
                    <button type="button" className="app-button" onClick={() => setConfirming(true)}>Submit draft</button>
                  </div>
                )}
              </div>
            )}
          </section>
          <section className="app-panel loan-panel">
            <h2>Eligibility assessment</h2>
            {loan.eligible == null && <p className="muted">Assessment is unavailable until submission.</p>}
            <dl className="customer-details">
              <div><dt>Result</dt><dd>{loan.eligible == null ? 'Pending assessment' : loan.eligible ? 'Eligible' : 'Ineligible'}</dd></div>
              <div><dt>Proposed EMI</dt><dd>{money(loan.proposedEmi)}</dd></div>
              <div><dt>FOIR</dt><dd>{loan.foirPercentage == null ? '—' : Number(loan.foirPercentage).toFixed(2) + '%'}</dd></div>
            </dl>
            {reasons.length > 0 && (
              <div className="loan-reasons">
                <h3>Eligibility reasons</h3>
                <ul>{reasons.map((reason, index) => <li key={index}>{reason}</li>)}</ul>
              </div>
            )}
          </section>
          <section className="app-panel loan-panel">
            <h2>Application history</h2>
            {historyError && <p role="alert" className="error-message">{historyError}</p>}
            {!history && !historyError && <p role="status">Loading history…</p>}
            {history?.length === 0 && <p className="muted">No history records yet.</p>}
            {history?.length > 0 && (
              <div className="table-scroll" role="region" aria-label="Application history" tabIndex="0">
                <table className="loans-table loan-history">
                  <thead><tr><th>Action</th><th>Previous status</th><th>New status</th><th>Performed by</th><th>Timestamp</th><th>Remarks</th></tr></thead>
                  <tbody>
                    {history.map((entry) => (
                      <tr key={entry.historyId}>
                        <th scope="row">{entry.action}</th><td>{loanStatus(entry.oldStatus)}</td>
                        <td>{loanStatus(entry.newStatus)}</td><td>{entry.performedBy}</td>
                        <td>{timestamp(entry.performedAt)}</td><td>{entry.remarks || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}
    </>
  );
}
