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
    <div className="utilities-page">
      <header className="customer-heading utilities-heading">
        <h1>Utilities</h1>
        <button type="button" className="app-button" onClick={refresh} disabled={running || loadingHistory}>
          Refresh alerts and history
        </button>
      </header>
      <div className="utility-overview">
        <section className="app-panel utility-panel">
          <h2>Overdue Review Utility</h2>
          <p>Checks applications under review, records one overdue alert per application, generates the pending review CSV, and logs the run.</p>
          <div className="customer-actions utility-actions">
            <button type="button" className="app-button button-primary" onClick={runNow} disabled={running}>
              {running ? 'Running…' : 'Run Utility Now'}
            </button>
            <button type="button" className="app-button" onClick={downloadCsv} disabled={downloading}>
              {downloading ? 'Downloading…' : 'Download CSV'}
            </button>
          </div>
          <p className="muted utility-download-note">Download CSV uses the report already generated for the current business date.</p>
          {downloadError && <p role="alert" className="error-message utility-feedback">{downloadError}</p>}
          {running && <p role="status" className="utility-feedback">Running overdue review…</p>}
          {runError && <p role="alert" className="error-message utility-feedback">{runError}</p>}
          {latest && (
            <div className="utility-feedback utility-result-panel" role={latest.result === 'FAILED' ? 'alert' : 'status'}>
              <p className="utility-result-heading">
                <ResultBadge result={latest.result} />
                <span>{resultMessages[latest.result]}</span>
              </p>
              <dl className="utility-result-counts numeric">
                <div><dt>Applications processed</dt><dd>{latest.applicationsProcessed}</dd></div>
                <div><dt>Alerts created</dt><dd>{latest.alertsCreated}</dd></div>
              </dl>
              {latest.errorMessage && <p className="utility-result-error">{latest.errorMessage}</p>}
            </div>
          )}
        </section>
        <section className="app-panel utility-panel">
          <h2>CoreDataPush Utility</h2>
          <p>Automatically pushes disbursed applications to NG_CORE_BANKING and moves them to EXIT once the push succeeds.</p>
          <p className="muted">Look for the SYSTEM entry in application history. The current API does not expose CoreDataPush execution logs.</p>
        </section>
      </div>
      <section className="app-panel utility-panel">
        <h2>System Alerts</h2>
        <p className="muted">These historical alerts may include applications that have since left review. See the Overdue Reviews report for current cases.</p>
        {!alerts && !alertsError && <p role="status">Loading alerts…</p>}
        {alertsError && <p role="alert" className="error-message">{alertsError}</p>}
        {alerts?.length === 0 && <p className="muted">No alerts recorded.</p>}
        {alerts?.length > 0 && (
          <div className="table-scroll" role="region" aria-label="System alerts" tabIndex="0">
            <table className="loans-table utility-table">
              <thead><tr><th>Alert ID</th><th>Application ID</th><th>Alert type</th><th>Created</th><th>Action</th></tr></thead>
              <tbody>{alerts.map((alert) => (
                <tr key={alert.alertId}>
                  <th scope="row" className="reference-text">{alert.alertId}</th><td className="reference-text">{alert.applicationId}</td>
                  <td>{alert.alertType}</td><td>{timestamp(alert.createdAt)}</td>
                  <td><Link to={'/loans/' + alert.applicationId} aria-label={'View application ' + alert.applicationId}>View Application</Link></td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        )}
      </section>
      <section className="app-panel utility-panel">
        <h2>Utility Execution History</h2>
        {!runs && !runsError && <p role="status">Loading execution history…</p>}
        {runsError && <p role="alert" className="error-message">{runsError}</p>}
        {runs?.length === 0 && <p className="muted">No overdue review runs recorded.</p>}
        {runs?.length > 0 && (
          <div className="table-scroll" role="region" aria-label="Utility execution history" tabIndex="0">
            <table className="loans-table loan-history utility-table">
              <thead><tr><th>Utility</th><th>Run ID</th><th>Started</th><th>Completed</th><th>Result</th><th className="utility-count">Applications processed</th><th className="utility-count">Alerts created</th><th>Error</th></tr></thead>
              <tbody>{runs.map((run) => (
                <tr key={run.runId}>
                  <td>{run.utilityName}</td><th scope="row" className="reference-text">{run.runId}</th>
                  <td>{timestamp(run.startedAt)}</td><td>{timestamp(run.completedAt)}</td>
                  <td><ResultBadge result={run.result} /></td>
                  <td className="utility-count">{run.applicationsProcessed}</td><td className="utility-count">{run.alertsCreated}</td>
                  <td>{run.errorMessage || '—'}</td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}

function ResultBadge({ result }) {
  return <span className="status-label" data-result={result}>{result}</span>;
}
