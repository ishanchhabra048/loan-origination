import { useEffect, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import api from '../api/client';
import { useAuth } from '../auth/AuthContext';
import { isCustomerId } from './customerUtils';
import { loanError, loanStatus, money, timestamp } from './loanUtils';

export default function LoanDetailsPage() {
  const { id } = useParams();
  const { state } = useLocation();
  return <LoanDetails key={id} id={id} initialNotice={state?.notice} />;
}

function LoanDetails({ id, initialNotice }) {
  const { employee } = useAuth();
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
  const [action, setAction] = useState('');
  const [reason, setReason] = useState('');
  const [processing, setProcessing] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [downloadError, setDownloadError] = useState('');
  const [disbursement, setDisbursement] = useState(null);
  const [disbursementError, setDisbursementError] = useState('');
  const isAdmin = employee.role === 'ADMIN';
  const canReview = isAdmin && loan?.status === 'UNDER_REVIEW';
  const canDisburse = isAdmin && loan?.status === 'APPROVED';
  const wasDisbursed = ['DISBURSED', 'EXIT'].includes(loan?.status);

  useEffect(() => {
    if (!isCustomerId(id)) { setError('Invalid application ID.'); return; }
    const controller = new AbortController();
    const { signal } = controller;
    setError('');
    setHistoryError('');
    setDisbursementError('');

    async function load() {
      try {
        const { data } = await api.get('/api/loans/' + id, { signal });
        if (signal.aborted) return;
        setLoan(data);

        if (['DISBURSED', 'EXIT'].includes(data.status)) {
          api.get('/api/loans/' + id + '/disbursement', { signal })
            .then(({ data: record }) => { if (!signal.aborted) setDisbursement(record); })
            .catch((failure) => {
              if (!signal.aborted) setDisbursementError(loanError(failure, 'Could not load the disbursement.', 'Stored disbursement not found.'));
            });
        }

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

  function chooseAction(nextAction) {
    setSubmitError('');
    setReason('');
    setAction(nextAction);
  }

  async function applyDecision(event) {
    event.preventDefault();
    if (processing || !action || error) return;
    if (action === 'disburse' ? !canDisburse : !canReview || (action === 'approve' && loan.eligible !== true)) return;

    const remarks = reason.trim();
    if (action === 'reject' && !remarks) {
      setSubmitError('Enter a rejection reason.');
      return;
    }

    setProcessing(true);
    setSubmitError('');
    setNotice('');
    try {
      if (action === 'disburse') {
        const { data } = await api.post('/api/loans/' + id + '/disburse');
        setDisbursement(data);
        setLoan({ ...loan, status: data.status });
        setNotice('Disbursement recorded successfully.');
      } else {
        const { data } = await api.post('/api/loans/' + id + '/' + action, { reason: remarks });
        setLoan(data);
        setNotice(action === 'approve' ? 'Application approved.' : 'Application rejected.');
      }
      setAction('');
      setHistory(null);
      setRevision(revision + 1);
    } catch (failure) {
      setSubmitError(loanError(failure, 'Could not complete the action. Refresh to check the current status.'));
      if (failure.response?.status === 409) {
        setAction('');
        setRevision(revision + 1);
      }
    } finally {
      setProcessing(false);
    }
  }

  async function downloadForm() {
    if (downloading) return;
    setDownloading(true);
    setDownloadError('');
    try {
      const { data, headers } = await api.get('/api/loans/' + id + '/form', { responseType: 'blob' });
      const filename = headers['content-disposition']?.match(/filename="?([a-z0-9-]+\.html)"?(?:;|$)/i)?.[1];
      const url = URL.createObjectURL(data);
      const link = document.createElement('a');
      link.href = url;
      link.download = filename || 'loan-' + id + '.html';
      document.body.append(link);
      link.click();
      link.remove();
      // Let the browser start the download before releasing its temporary URL.
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (failure) {
      setDownloadError(loanError(failure, 'Could not download the application form.', 'Application form not found.'));
    } finally {
      setDownloading(false);
    }
  }

  return (
    <>
      <header className="customer-heading">
        <h1>Application details</h1>
        <div className="customer-actions">
          <Link to="/loans">Back to loan applications</Link>
          {loan && <button type="button" className="app-button" disabled={processing || submitting}
            onClick={() => setRevision(revision + 1)}>Refresh application</button>}
        </div>
      </header>
      {error && <p role="alert" className="error-message">{error}</p>}
      {!loan && !error && <p role="status">Loading application…</p>}
      {notice && <p className="customer-success" role="status">{notice}</p>}
      {submitError && <p className="error-message" role="alert">{submitError}</p>}
      {loan && (
        <>
          <section className="app-panel loan-panel">
            <div className="customer-heading loan-reference">
              <h2 className="reference-text">{loan.applicationNumber}</h2>
              <span className="status-label" data-status={loan.status}>{loanStatus(loan.status)}</span>
            </div>
            <div className="detail-group">
              <h3>Customer and application</h3>
              <dl className="customer-details">
                <div><dt>Customer</dt><dd><Link to={'/customers/' + loan.customerId}>{customer?.name ?? ('Customer ' + loan.customerId)}</Link></dd></div>
                <div><dt>Customer ID</dt><dd>{loan.customerId}</dd></div>
                <div><dt>Product</dt><dd>{loan.product}</dd></div>
                <div><dt>Branch</dt><dd>{loan.branchName} ({loan.branchCode})</dd></div>
                <div><dt>Created</dt><dd>{timestamp(loan.createdAt)}</dd></div>
                <div><dt>Submitted</dt><dd>{timestamp(loan.submittedAt)}</dd></div>
                <div><dt>Has co-borrower</dt><dd>{loan.hasCoBorrower ? 'Yes' : 'No'}</dd></div>
              </dl>
            </div>
            {customerError && <p className="muted">{customerError}</p>}
            <div className="detail-group">
              <h3>Financial details</h3>
              <dl className="customer-details">
                <div><dt>Requested amount</dt><dd className="numeric">{money(loan.requestedAmount)}</dd></div>
                <div><dt>Tenure</dt><dd>{loan.tenureMonths} months</dd></div>
                <div><dt>Annual interest rate</dt><dd className="numeric">{loan.annualInterestRate == null ? '—' : loan.annualInterestRate + '%'}</dd></div>
                <div><dt>Monthly net income</dt><dd className="numeric">{money(loan.monthlyIncome)}</dd></div>
                <div><dt>Existing monthly obligations</dt><dd className="numeric">{money(loan.existingMonthlyObligations)}</dd></div>
              </dl>
            </div>
            {(loan.decidedAt || loan.reviewerCode || loan.decisionReason) && (
              <div className="detail-group">
                <h3>Credit decision</h3>
                <dl className="customer-details">
                  {loan.decidedAt && <div><dt>Credit decision at</dt><dd>{timestamp(loan.decidedAt)}</dd></div>}
                  {loan.reviewerCode && <div><dt>Reviewer</dt><dd>{loan.reviewerCode}</dd></div>}
                  {loan.decisionReason && <div><dt>Decision remarks</dt><dd>{loan.decisionReason}</dd></div>}
                </dl>
              </div>
            )}
            <div className="detail-group">
              <h3>Eligibility assessment</h3>
              {loan.eligible == null && <p className="muted">Assessment is unavailable until submission.</p>}
              <dl className="customer-details">
                <div><dt>Result</dt><dd><span className="status-label eligibility-label" data-eligible={loan.eligible}>{loan.eligible == null ? 'Pending assessment' : loan.eligible ? 'Eligible' : 'Ineligible'}</span></dd></div>
                <div><dt>Proposed EMI</dt><dd className="numeric">{money(loan.proposedEmi)}</dd></div>
                <div><dt>FOIR</dt><dd className="numeric">{loan.foirPercentage == null ? '—' : Number(loan.foirPercentage).toFixed(2) + '%'}</dd></div>
              </dl>
              {reasons.length > 0 && (
                <div className="loan-reasons">
                  <h4>Eligibility reasons</h4>
                  <ul>{reasons.map((reason, index) => <li key={index}>{reason}</li>)}</ul>
                </div>
              )}
            </div>
            {(loan.status === 'APPROVED' || wasDisbursed) && (
              <div className="loan-submit">
                <button type="button" className="app-button" onClick={downloadForm} disabled={downloading}>
                  {downloading ? 'Downloading…' : 'Download Application Form'}
                </button>
                {downloadError && <p className="error-message" role="alert">{downloadError}</p>}
              </div>
            )}
            {!error && (canReview || canDisburse) && (
              <div className="detail-group">
                <h3>{canReview ? 'Credit actions' : 'Disbursement action'}</h3>
                {action ? (
                  <form className="loan-form" onSubmit={applyDecision}>
                    {action === 'disburse' ? (
                      <p>Confirm simulated disbursement of <strong className="numeric">{money(loan.requestedAmount)}</strong> for
                        {' '}{customer?.name ?? ('customer ID ' + loan.customerId)} on application <span className="reference-text">{loan.applicationNumber}</span>.</p>
                    ) : (
                      <label htmlFor="credit-reason">
                        {action === 'reject' ? 'Rejection reason' : 'Approval remarks (optional)'}
                        <textarea id="credit-reason" maxLength={500} value={reason} disabled={processing}
                          onChange={(event) => setReason(event.target.value)} />
                      </label>
                    )}
                    <div className="customer-actions">
                      <button className={action === 'reject' ? 'app-button button-danger' : 'app-button button-primary'} disabled={processing}>
                        {processing ? 'Processing…' : action === 'approve' ? 'Confirm approval' : action === 'reject' ? 'Confirm rejection' : 'Confirm disbursement'}
                      </button>
                      <button type="button" className="app-button" disabled={processing} onClick={() => chooseAction('')}>Cancel</button>
                    </div>
                  </form>
                ) : (
                  <div className="customer-actions">
                    {canReview && loan.eligible === true && <button type="button" className="app-button button-primary" onClick={() => chooseAction('approve')}>Approve application</button>}
                    {canReview && <button type="button" className="app-button button-danger" onClick={() => chooseAction('reject')}>Reject application</button>}
                    {canDisburse && <button type="button" className="app-button button-primary" onClick={() => chooseAction('disburse')}>Disburse loan</button>}
                  </div>
                )}
              </div>
            )}
            {loan.status === 'DRAFT' && !error && (
              <div className="loan-submit">
                {confirming ? (
                  <>
                    <p>Submit this draft for eligibility assessment? You cannot edit it after submission.</p>
                    <div className="customer-actions">
                      <button type="button" className="app-button button-primary" disabled={submitting} onClick={submit}>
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
          {wasDisbursed && (
            <section className="app-panel loan-panel">
              <h2>Disbursement details</h2>
              {disbursementError && <p className="error-message" role="alert">{disbursementError}</p>}
              {!disbursement && !disbursementError && <p role="status">Loading disbursement…</p>}
              {disbursement && (
                <dl className="customer-details">
                  <div><dt>Application</dt><dd className="reference-text">{disbursement.applicationNumber}</dd></div>
                  <div><dt>Customer</dt><dd>{disbursement.customerName || '—'}</dd></div>
                  <div><dt>Disbursed amount</dt><dd className="numeric">{money(disbursement.amount)}</dd></div>
                  <div><dt>Transaction reference</dt><dd className="reference-text">{disbursement.reference}</dd></div>
                  <div><dt>Disbursed at</dt><dd>{timestamp(disbursement.disbursedAt)}</dd></div>
                </dl>
              )}
            </section>
          )}
          <section className="app-panel loan-panel">
            <h2>Application history</h2>
            {historyError && <p role="alert" className="error-message">{historyError}</p>}
            {!history && !historyError && <p role="status">Loading history…</p>}
            {history?.length === 0 && <p className="muted">No history records yet.</p>}
            {history?.length > 0 && (
              <div className="table-scroll" role="region" aria-label="Application history" tabIndex="0">
                <table className="loans-table loan-history record-table">
                  <thead><tr><th>Action</th><th>Previous status</th><th>New status</th><th>Performed by</th><th>Timestamp</th><th>Remarks</th></tr></thead>
                  <tbody>
                    {history.map((entry) => (
                      <tr key={entry.historyId}>
                        <th scope="row">{entry.action}</th><td>{loanStatus(entry.oldStatus)}</td>
                        <td>{loanStatus(entry.newStatus)}</td><td>{entry.performedBy}</td>
                        <td>{timestamp(entry.performedAt)}</td><td className="table-description">{entry.remarks || '—'}</td>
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
