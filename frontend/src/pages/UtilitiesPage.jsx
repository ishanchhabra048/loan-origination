import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import api from '../api/client';
import { loanError, timestamp } from './loanUtils';
import './operations.css';

const overdueApi = '/api/utilities/overdue-review';
const resultMessages = {
  SUCCESS: 'Overdue review completed successfully.',
  PARTIAL: 'Overdue review completed with issues.',
  FAILED: 'Overdue review failed.',
};

export default function UtilitiesPage() {
  const [alerts, setAlerts] = useState(null);
  const [runs, setRuns] = useState(null);
  const [alertsError, setAlertsError] = useState('');
  const [runsError, setRunsError] = useState('');
  const [runError, setRunError] = useState('');
  const [latest, setLatest] = useState(null);
  const [running, setRunning] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [downloadError, setDownloadError] = useState('');
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;

    api.get(overdueApi + '/alerts', { signal })
      .then(({ data }) => { if (!signal.aborted) setAlerts(data); })
      .catch((error) => { if (!signal.aborted) setAlertsError(loanError(error, 'Could not load alerts.', 'Alerts endpoint not found.')); });
    api.get(overdueApi + '/runs', { signal })
      .then(({ data }) => { if (!signal.aborted) setRuns(data); })
      .catch((error) => { if (!signal.aborted) setRunsError(loanError(error, 'Could not load execution history.', 'History endpoint not found.')); });

    return () => controller.abort();
  }, [revision]);

  function refresh() {
    setAlerts(null);
    setRuns(null);
    setAlertsError('');
    setRunsError('');
    setRevision((previous) => previous + 1);
  }

  async function runNow() {
    if (running) return;
    setRunning(true);
    setLatest(null);
    setRunError('');
    setDownloadError('');
    try {
      const { data } = await api.post(overdueApi + '/run');
      setLatest(data);
    } catch (error) {
      // A failed run returns the persisted run record with HTTP 500.
      const run = error.response?.data;
      if (run?.result === 'FAILED') {
        setLatest(run);
      } else {
        setRunError(loanError(error, 'Could not confirm the utility result. Check execution history.', 'Utility endpoint not found.'));
      }
    } finally {
      refresh();
      setRunning(false);
    }
  }

  async function downloadCsv() {
    if (downloading) return;
    setDownloading(true);
    setDownloadError('');

    try {
      const { data, headers } = await api.get(overdueApi + '/download', { responseType: 'blob' });
      const filename = headers['content-disposition']?.match(/filename="?([a-z0-9_]+\.csv)"?(?:;|$)/i)?.[1];
      const url = URL.createObjectURL(data);
      const link = document.createElement('a');
      link.href = url;
      link.download = filename || 'pending_reviews.csv';
      document.body.append(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (error) {
      setDownloadError(loanError(error, 'Could not download the CSV. Please try again.',
        'No CSV report available for the current business date. Please run the utility first.'));
    } finally {
      setDownloading(false);
    }
  }

  const loadingHistory = (!alerts && !alertsError) || (!runs && !runsError);

  return (
    <>
      <header className="customer-heading">
        <h1>Utilities</h1>
        <button type="button" className="app-button" onClick={refresh} disabled={running || loadingHistory}>
          Refresh alerts and history
        </button>
      </header>
      <section className="app-panel loan-panel">
        <h2>Overdue Review Utility</h2>
        <p>Checks pending under-review applications, records overdue alerts once per application, generates the pending review CSV, and logs the run result.</p>
        <p className="muted">Download the existing CSV for the current business date.</p>
        <div className="customer-actions">
          <button type="button" className="app-button" onClick={runNow} disabled={running}>
            {running ? 'Running…' : 'Run Utility Now'}
          </button>
          <button type="button" className="app-button" onClick={downloadCsv} disabled={downloading}>
            {downloading ? 'Downloading…' : 'Download CSV'}
          </button>
        </div>
        {downloadError && <p role="alert" className="error-message utility-feedback">{downloadError}</p>}
        {running && <p role="status" className="utility-feedback">Running overdue review…</p>}
        {runError && <p role="alert" className="error-message utility-feedback">{runError}</p>}
        {latest && (
          <div className="utility-feedback" role={latest.result === 'FAILED' ? 'alert' : 'status'}>
            <p><ResultBadge result={latest.result} /> {resultMessages[latest.result]}</p>
            <p>Applications processed: {latest.applicationsProcessed}. Alerts created: {latest.alertsCreated}.</p>
            {latest.errorMessage && <p>{latest.errorMessage}</p>}
          </div>
        )}
      </section>
      <section className="app-panel loan-panel">
        <h2>CoreDataPush Utility</h2>
        <p>Automatically finds disbursed applications, writes their records to NG_CORE_BANKING, and moves them to EXIT after a successful push.</p>
        <p className="muted">View the SYSTEM core data push entry in application history. CoreDataPush execution logs are not available through the current API.</p>
      </section>
      <section className="app-panel loan-panel">
        <h2>System Alerts</h2>
        <p className="muted">These historical alerts may include applications that have since left review. See the Overdue Reviews report for current cases.</p>
        {!alerts && !alertsError && <p role="status">Loading alerts…</p>}
        {alertsError && <p role="alert" className="error-message">{alertsError}</p>}
        {alerts?.length === 0 && <p>No alerts recorded.</p>}
        {alerts?.length > 0 && (
          <div className="table-scroll" role="region" aria-label="System alerts" tabIndex="0">
            <table className="loans-table">
              <thead><tr><th>Alert ID</th><th>Application ID</th><th>Alert type</th><th>Created</th><th>Action</th></tr></thead>
              <tbody>{alerts.map((alert) => (
                <tr key={alert.alertId}>
                  <th scope="row">{alert.alertId}</th><td>{alert.applicationId}</td>
                  <td>{alert.alertType}</td><td>{timestamp(alert.createdAt)}</td>
                  <td><Link to={'/loans/' + alert.applicationId}>View Application</Link></td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        )}
      </section>
      <section className="app-panel loan-panel">
        <h2>Utility Execution History</h2>
        {!runs && !runsError && <p role="status">Loading execution history…</p>}
        {runsError && <p role="alert" className="error-message">{runsError}</p>}
        {runs?.length === 0 && <p>No overdue review runs recorded.</p>}
        {runs?.length > 0 && (
          <div className="table-scroll" role="region" aria-label="Utility execution history" tabIndex="0">
            <table className="loans-table loan-history">
              <thead><tr><th>Utility</th><th>Run ID</th><th>Started</th><th>Completed</th><th>Result</th><th>Applications processed</th><th>Alerts created</th><th>Error</th></tr></thead>
              <tbody>{runs.map((run) => (
                <tr key={run.runId}>
                  <td>{run.utilityName}</td><th scope="row">{run.runId}</th>
                  <td>{timestamp(run.startedAt)}</td><td>{timestamp(run.completedAt)}</td>
                  <td><ResultBadge result={run.result} /></td><td>{run.applicationsProcessed}</td><td>{run.alertsCreated}</td>
                  <td>{run.errorMessage || '—'}</td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}

function ResultBadge({ result }) {
  return <span className="status-label utility-result" data-result={result}>{result}</span>;
}
