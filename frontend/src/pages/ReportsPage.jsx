import { useState } from 'react';
import { Link } from 'react-router-dom';
import api from '../api/client';
import { displayDate } from './customerUtils';
import { loanError, loanStatus, loanStatuses, money } from './loanUtils';
import './operations.css';

const reportNames = {
  'application-register': 'Application Register',
  pipeline: 'Product Pipeline',
  disbursements: 'Disbursement Summary',
  'overdue-reviews': 'Overdue Reviews',
  'customers-without-disbursement': 'Customers Without Disbursement',
  'repeat-applicants': 'Repeat Applicants',
};

const customerColumns = [
  ['Customer ID', 'customerId', (id) => <Link to={'/customers/' + id}>{id}</Link>],
  ['Customer name', 'customerName'],
];
const branchColumns = [['Branch code', 'branchCode'], ['Branch name', 'branchName']];
const pipelineTotals = [['Application count', 'applicationCount'], ['Total requested amount', 'totalRequestedAmount', money]];
const descriptions = {
  'overdue-reviews': 'Current under-review applications waiting more than two calendar days, as of the backend business date.',
  'customers-without-disbursement': 'Customers with at least one loan application who have never received a disbursement.',
};
const reportColumnStyles = {
  applicationNumber: 'reference-text table-description',
  customerName: 'table-description',
  branchName: 'table-description',
  requestedAmount: 'table-number',
  totalRequestedAmount: 'table-number',
  totalDisbursedAmount: 'table-number',
  proposedEmi: 'table-number',
  applicationCount: 'table-number',
  disbursementCount: 'table-number',
  daysWaiting: 'table-number',
};

function readReportRows(json) {
  // Preserve SQL decimal amounts as text for INR formatting when the browser exposes the JSON source.
  return JSON.parse(json, (key, value, context) => {
    if (typeof value === 'number' && (key.endsWith('Amount') || key === 'proposedEmi')) {
      return context?.source ?? value;
    }
    return value;
  });
}

function statusLabel(status) {
  return <span className="status-label" data-status={status}>{loanStatus(status)}</span>;
}

function reportColumns(report, filters) {
  switch (report) {
    case 'application-register':
      return [
        ['Application number', 'applicationNumber'], ['Customer name', 'customerName'], ['Product', 'product'],
        ['Requested amount', 'requestedAmount', money], ['Proposed EMI', 'proposedEmi', money],
        ['Status', 'status', statusLabel], ['Submission date', 'submissionDate', displayDate],
      ];
    case 'pipeline':
      return filters.pipelineGroup === 'branch-product'
        ? [...branchColumns, ['Product', 'product'], ...pipelineTotals]
        : [['Product', 'product'], ['Status', 'status', statusLabel], ...pipelineTotals];
    case 'disbursements':
      return [
        ['Period', 'period', filters.period === 'daily' ? displayDate : null],
        ...(filters.branchWise ? branchColumns : []),
        ['Disbursement count', 'disbursementCount'], ['Total disbursed amount', 'totalDisbursedAmount', money],
      ];
    case 'overdue-reviews':
      return [
        ['Application number', 'applicationNumber'], ['Customer name', 'customerName'],
        ['Requested amount', 'requestedAmount', money], ['Submission date', 'submissionDate', displayDate],
        ['Days waiting', 'daysWaiting'],
      ];
    case 'repeat-applicants':
      return [...customerColumns, ...pipelineTotals];
    default:
      return customerColumns;
  }
}

export default function ReportsPage() {
  const [report, setReport] = useState('application-register');

  return (
    <>
      <h1>Reports</h1>
      <div className="report-selector">
        <label htmlFor="report-category">Report category</label>
        <select id="report-category" value={report} onChange={(event) => setReport(event.target.value)}>
          {Object.entries(reportNames).map(([value, name]) => <option key={value} value={value}>{name}</option>)}
        </select>
      </div>
      <ReportPanel key={report} report={report} />
    </>
  );
}

function ReportPanel({ report }) {
  const [filters, setFilters] = useState({
    product: '', status: '', pipelineGroup: 'product-status',
    startDate: '', endDate: '', period: 'daily', branchWise: false,
  });
  const [rows, setRows] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  function updateFilter(event) {
    const { name, value, type, checked } = event.target;
    setFilters({ ...filters, [name]: type === 'checkbox' ? checked : value });
    setRows(null);
    setError('');
  }

  async function generate(event) {
    event.preventDefault();
    if (loading) return;
    setRows(null);
    setError('');

    const { product, status, pipelineGroup, startDate, endDate, period, branchWise } = filters;
    let params = {};
    if (report === 'application-register') {
      params = { product: product || undefined, status: status || undefined };
    } else if (report === 'pipeline') {
      params = { groupBy: pipelineGroup };
    } else if (report === 'disbursements') {
      if (![startDate, endDate].every((date) => /^[1-9]\d{3}-\d{2}-\d{2}$/.test(date))) {
        setError('Enter a start and end date between years 1000 and 9999.');
        return;
      }
      if (startDate > endDate) {
        setError('Start date must be on or before end date.');
        return;
      }
      params = { startDate, endDate, groupBy: period, branchWise };
    }

    setLoading(true);
    try {
      const { data } = await api.get('/api/reports/' + report, { params, transformResponse: [readReportRows] });
      setRows(data);
    } catch (failure) {
      setError(loanError(failure, 'Could not generate the report. Please try again.', 'Report endpoint not found.'));
    } finally {
      setLoading(false);
    }
  }

  const columns = reportColumns(report, filters);

  return (
    <section className="app-panel loan-panel report-panel">
      <h2>{reportNames[report]}</h2>
      {descriptions[report] && <p className="muted">{descriptions[report]}</p>}
      <form onSubmit={generate} noValidate>
        <fieldset className="loan-filters report-filters" disabled={loading} aria-label="Report filters">
          {report === 'application-register' && (
            <>
              <div><label htmlFor="report-product">Product</label>
                <select id="report-product" name="product" value={filters.product} onChange={updateFilter}>
                  <option value="">All Products</option><option>PERSONAL</option><option>EDUCATION</option>
                </select>
              </div>
              <div><label htmlFor="report-status">Status</label>
                <select id="report-status" name="status" value={filters.status} onChange={updateFilter}>
                  <option value="">All Statuses</option>
                  {Object.entries(loanStatuses).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                </select>
              </div>
            </>
          )}
          {report === 'pipeline' && (
            <div><label htmlFor="pipeline-group">Group by</label>
              <select id="pipeline-group" name="pipelineGroup" value={filters.pipelineGroup} onChange={updateFilter}>
                <option value="product-status">Product and status</option>
                <option value="branch-product">Branch and product</option>
              </select>
            </div>
          )}
          {report === 'disbursements' && (
            <>
              <div><label htmlFor="start-date">Start date</label>
                <input id="start-date" type="date" name="startDate" value={filters.startDate} onChange={updateFilter} required />
              </div>
              <div><label htmlFor="end-date">End date</label>
                <input id="end-date" type="date" name="endDate" value={filters.endDate} onChange={updateFilter} required />
              </div>
              <div><label htmlFor="report-period">Group by</label>
                <select id="report-period" name="period" value={filters.period} onChange={updateFilter}>
                  <option value="daily">Daily</option><option value="monthly">Monthly</option><option value="quarterly">Quarterly</option>
                </select>
              </div>
              <label className="branch-toggle">
                <input type="checkbox" name="branchWise" checked={filters.branchWise} onChange={updateFilter} /> Branch-wise
              </label>
            </>
          )}
          <button className="app-button button-primary" type="submit">{loading ? 'Generating…' : 'Generate Report'}</button>
        </fieldset>
      </form>
      {loading && <p role="status">Loading report…</p>}
      {error && <p role="alert" className="error-message">{error}</p>}
      {rows?.length === 0 && <p role="status" className="muted">No results for this report.</p>}
      {rows?.length > 0 && (
        <div className="table-scroll" role="region" aria-label={reportNames[report] + ' results'} tabIndex="0">
          <table className="loans-table record-table">
            <thead>
              <tr>{columns.map(([label, field]) => (
                <th key={field} className={reportColumnStyles[field] === 'table-number' ? 'table-number' : undefined} scope="col">{label}</th>
              ))}</tr>
            </thead>
            <tbody>
              {rows.map((row, index) => (
                <tr key={index}>{columns.map(([, field, format]) => (
                  <td key={field} className={reportColumnStyles[field]}>{format ? format(row[field]) : row[field] ?? '—'}</td>
                ))}</tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
