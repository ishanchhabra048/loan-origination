import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import api from '../api/client';
import { isCustomerId } from './customerUtils';
import { loanError, money } from './loanUtils';

const emptyDraft = {
  product: '', branchCode: '', branchName: '', requestedAmount: '',
  tenureMonths: '', monthlyIncome: '', existingMonthlyObligations: '0', hasCoBorrower: false,
};

const fieldGroups = [
  ['Branch', [['branchCode', 'Branch code', 10], ['branchName', 'Branch name', 60]]],
  ['Loan terms', [['requestedAmount', 'Requested amount (₹)'], ['tenureMonths', 'Tenure (months)']]],
  ['Income and obligations', [
    ['monthlyIncome', 'Monthly net income (₹)'],
    ['existingMonthlyObligations', 'Existing monthly obligations (₹, optional)'],
  ]],
];

export default function LoanFormPage() {
  const { id } = useParams();
  const [params] = useSearchParams();
  const customerId = params.get('customerId') ?? '';
  return <LoanForm key={id ?? customerId} id={id} initialCustomerId={customerId} />;
}

function LoanForm({ id, initialCustomerId }) {
  const navigate = useNavigate();
  const editing = Boolean(id);
  const [draft, setDraft] = useState(emptyDraft);
  const [products, setProducts] = useState([]);
  const [ready, setReady] = useState(false);
  const [blocked, setBlocked] = useState('');
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const [customer, setCustomer] = useState(null);
  const [searchType, setSearchType] = useState('id');
  const [query, setQuery] = useState(initialCustomerId);
  const [matches, setMatches] = useState(null);
  const [finding, setFinding] = useState(false);
  const [searchError, setSearchError] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;

    async function loadForm() {
      try {
        if (editing) {
          if (!isCustomerId(id)) { setBlocked('Invalid application ID.'); return; }
          const { data } = await api.get('/api/loans/' + id, { signal });
          if (signal.aborted) return;
          if (data.status !== 'DRAFT') { setBlocked('Only draft applications can be edited.'); return; }
          setDraft(data);
        }
        const { data } = await api.get('/api/products', { signal });
        if (!signal.aborted) { setProducts(data); setReady(true); }
      } catch (failure) {
        if (!signal.aborted) setBlocked(loanError(failure, 'Could not load the loan form.'));
      }
    }

    async function loadCustomer() {
      if (!initialCustomerId || editing) return;
      if (!isCustomerId(initialCustomerId)) { setSearchError('Enter a valid customer ID.'); return; }
      setFinding(true);
      try {
        const { data } = await api.get('/api/customers/' + initialCustomerId, { signal });
        if (!signal.aborted) setCustomer(data);
      } catch (failure) {
        if (!signal.aborted) setSearchError(loanError(failure, 'Could not load the customer.', 'Customer not found.'));
      } finally {
        if (!signal.aborted) setFinding(false);
      }
    }

    loadForm();
    loadCustomer();
    return () => controller.abort();
  }, [id, editing, initialCustomerId]);

  const config = products.find((product) => product.productCode === draft.product);

  async function findCustomer(event) {
    event.preventDefault();
    setSearchError('');
    setMatches(null);
    const value = query.trim();
    if (!value || (searchType === 'id' && !isCustomerId(value))) {
      setSearchError(searchType === 'id' ? 'Enter a valid customer ID.' : 'Enter a customer name.');
      return;
    }

    setFinding(true);
    try {
      if (searchType === 'id') {
        const { data } = await api.get('/api/customers/' + value);
        setCustomer(data);
      } else {
        const { data } = await api.get('/api/customers/search', { params: { name: value } });
        setMatches(data);
      }
    } catch (failure) {
      setSearchError(loanError(failure, 'Could not search for customers.', 'Customer not found.'));
    } finally {
      setFinding(false);
    }
  }

  async function saveDraft(event) {
    event.preventDefault();
    if (saving) return;
    setError('');
    const payload = {
      branchCode: draft.branchCode.trim(),
      branchName: draft.branchName.trim(),
      requestedAmount: String(draft.requestedAmount).trim(),
      monthlyIncome: String(draft.monthlyIncome).trim(),
      existingMonthlyObligations: String(draft.existingMonthlyObligations).trim() || '0',
      tenureMonths: Number(draft.tenureMonths),
      hasCoBorrower: draft.hasCoBorrower,
    };

    if ((!editing && !customer) || !config || !payload.branchCode || !payload.branchName) {
      setError('Select a customer and product, and enter both branch fields.');
      return;
    }
    const decimal = /^\d{1,13}(\.\d{1,2})?$/;
    if (![payload.requestedAmount, payload.monthlyIncome, payload.existingMonthlyObligations].every((value) => decimal.test(value))
      || Number(payload.requestedAmount) <= 0 || Number(payload.monthlyIncome) <= 0) {
      setError('Enter positive amounts for the loan and income, and nonnegative obligations. Use up to two decimal places.');
      return;
    }
    if (!/^\d+$/.test(String(draft.tenureMonths).trim()) || payload.tenureMonths < 1 || payload.tenureMonths > 2147483647) {
      setError('Enter a positive whole-number tenure in months.');
      return;
    }

    setSaving(true);
    try {
      if (editing) {
        await api.put('/api/loans/' + id, payload);
        navigate('/loans/' + id, { replace: true, state: { notice: 'Draft updated.' } });
      } else {
        const { data } = await api.post('/api/loans', { ...payload, customerId: customer.customerId, product: draft.product });
        navigate('/loans/' + data.applicationId, { replace: true, state: { notice: 'Draft created successfully.' } });
      }
    } catch (failure) {
      setError(loanError(failure, 'Could not save the draft. Please try again.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <>
      <header className="customer-heading">
        <h1>{editing ? 'Edit Draft' : 'New Application'}</h1>
        <Link to={editing ? '/loans/' + id : '/loans'}>{editing ? 'Back to application' : 'Back to loan applications'}</Link>
      </header>
      {blocked && <p className="error-message" role="alert">{blocked}</p>}
      {!ready && !blocked && <p role="status">Loading loan form…</p>}
      {ready && !editing && (
        <section className="app-panel loan-panel">
          <h2>Customer</h2>
          {customer ? (
            <div className="customer-actions">
              <span>Selected: {customer.name} (ID {customer.customerId})</span>
              <button className="app-button" type="button" onClick={() => { setCustomer(null); setMatches(null); }}>Change customer</button>
            </div>
          ) : (
            <>
              <form className="loan-filters" onSubmit={findCustomer}>
                <div>
                  <label htmlFor="loan-customer-search-type">Find by</label>
                  <select id="loan-customer-search-type" value={searchType} disabled={finding} onChange={(event) => {
                    setSearchType(event.target.value); setQuery(''); setMatches(null); setSearchError('');
                  }}>
                    <option value="id">Customer ID</option><option value="name">Customer name</option>
                  </select>
                </div>
                <label>{searchType === 'id' ? 'Customer ID' : 'Customer name'}
                  <input value={query} disabled={finding} onChange={(event) => setQuery(event.target.value)} />
                </label>
                <button className="app-button" disabled={finding}>{finding ? 'Finding…' : 'Find customer'}</button>
              </form>
              {searchError && <p role="alert" className="error-message">{searchError}</p>}
              {matches?.length === 0 && <p>No customers matched.</p>}
              {matches?.length > 0 && (
                <ul className="loan-customer-results">{matches.map((match) => (
                  <li key={match.customerId}>
                    <button type="button" className="app-button" onClick={() => setCustomer(match)}>
                      Select {match.name} (ID {match.customerId})
                    </button>
                  </li>
                ))}</ul>
              )}
            </>
          )}
        </section>
      )}
      {ready && (
        <section className="app-panel loan-panel">
          <h2>Loan details</h2>
          <form className="loan-form" onSubmit={saveDraft} noValidate>
            {error && <p className="error-message" role="alert">{error}</p>}
            {editing && <p>Customer ID {draft.customerId} · Product {draft.product}</p>}
            {!editing && (
              <div className="loan-product-field">
                <label htmlFor="loan-product">Loan product</label>
                <select id="loan-product" required value={draft.product} onChange={(event) => setDraft({ ...draft, product: event.target.value })}>
                  <option value="">Select a product</option>
                  {products.map(({ productCode }) => <option key={productCode}>{productCode}</option>)}
                </select>
              </div>
            )}
            {config && (
              <aside className="loan-config">
                <h3>Configured limits</h3>
                <dl className="customer-details">
                  <div><dt>Loan amount range</dt><dd className="numeric">{money(config.minAmount)} – {money(config.maxAmount)}</dd></div>
                  <div><dt>Tenure range</dt><dd>{config.minTenure}–{config.maxTenure} months</dd></div>
                  <div><dt>Minimum monthly income</dt><dd className="numeric">{money(config.minIncome)}</dd></div>
                  <div><dt>Configured annual interest</dt><dd className="numeric">{config.annualRate}%</dd></div>
                  <div><dt>Co-borrower allowed</dt><dd>{config.coBorrowerAllowed ? 'Yes' : 'No'}</dd></div>
                </dl>
                <p className="muted">Eligibility is assessed when you submit the draft.</p>
              </aside>
            )}
            <p className="muted form-note">Fields are required unless marked optional.</p>
            {fieldGroups.map(([title, fields]) => (
              <fieldset className="form-group" key={title}>
                <legend>{title}</legend>
                <div className="form-grid">
                  {fields.map(([name, label, maxLength]) => (
                    <div key={name}>
                      <label htmlFor={'loan-' + name}>{label}</label>
                      <input id={'loan-' + name} name={name} className={maxLength ? undefined : 'numeric'}
                        required={name !== 'existingMonthlyObligations'} maxLength={maxLength}
                        inputMode={maxLength ? 'text' : name === 'tenureMonths' ? 'numeric' : 'decimal'}
                        value={draft[name]} onChange={(event) => setDraft({ ...draft, [name]: event.target.value })} />
                    </div>
                  ))}
                </div>
              </fieldset>
            ))}
            <label className="loan-checkbox">
              <input type="checkbox" checked={draft.hasCoBorrower}
                onChange={(event) => setDraft({ ...draft, hasCoBorrower: event.target.checked })} />
              Has co-borrower
            </label>
            {draft.hasCoBorrower && config && !config.coBorrowerAllowed && (
              <p className="muted">This product does not allow a co-borrower. The backend checks this on submission.</p>
            )}
            <button className="app-button button-primary" disabled={saving}>{saving ? 'Saving…' : 'Save draft'}</button>
          </form>
        </section>
      )}
    </>
  );
}
