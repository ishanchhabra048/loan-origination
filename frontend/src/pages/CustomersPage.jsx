import { useState } from 'react';
import { Link } from 'react-router-dom';
import api from '../api/client';
import { customerError, isCustomerId } from './customerUtils';

const labels = { id: 'Customer ID', name: 'Customer name', mobile: 'Mobile number' };

export default function CustomersPage() {
  const [type, setType] = useState('id');
  const [query, setQuery] = useState('');
  const [customers, setCustomers] = useState(null);
  const [loading, setLoading] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');

  async function search(event) {
    event.preventDefault();
    if (loading) return;
    const value = query.trim();
    setCustomers(null);
    setErrorMessage('');

    if (!value) {
      setErrorMessage('Enter a search value.');
      return;
    }
    if (type === 'id' && !isCustomerId(value)) {
      setErrorMessage('Enter a valid positive customer ID.');
      return;
    }
    if (type === 'mobile' && !/^[0-9]{10}$/.test(value)) {
      setErrorMessage('Enter a 10-digit mobile number.');
      return;
    }

    setLoading(true);
    try {
      if (type === 'id') {
        const { data } = await api.get('/api/customers/' + value);
        setCustomers([data]);
      } else {
        const { data } = await api.get('/api/customers/search', { params: { [type]: value } });
        // Name search returns a list. A mobile match returns one customer.
        setCustomers(type === 'name' ? data : [data]);
      }
    } catch (error) {
      setErrorMessage(customerError(error, 'Could not search for customers. Please try again.'));
    } finally {
      setLoading(false);
    }
  }

  return (
    <>
      <header className="customer-heading">
        <h1>Customers</h1>
        <Link className="app-button customer-action button-primary" to="/customers/new">New Customer</Link>
      </header>
      <section className="app-panel customer-panel">
        <h2>Find a customer</h2>
        <form className="customer-search" onSubmit={search}>
          <div>
            <label htmlFor="search-type">Search by</label>
            <select id="search-type" value={type} disabled={loading} onChange={(event) => {
              setType(event.target.value);
              setQuery('');
              setCustomers(null);
              setErrorMessage('');
            }}>
              {Object.entries(labels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
            </select>
          </div>
          <div>
            <label htmlFor="customer-query">{labels[type]}</label>
            <input id="customer-query" value={query} onChange={(event) => setQuery(event.target.value)}
              inputMode={type === 'name' ? 'text' : 'numeric'} disabled={loading} />
          </div>
          <button type="submit" className="app-button customer-action" disabled={loading}>
            {loading ? 'Searching…' : 'Search'}
          </button>
        </form>
        {errorMessage && <p className="error-message" role="alert">{errorMessage}</p>}
        {loading && <p className="muted" role="status">Searching for customers…</p>}
        {!loading && !errorMessage && customers === null && (
          <p className="muted">Search by customer ID, name, or mobile number.</p>
        )}
        {customers?.length === 0 && <p className="muted" role="status">No matching customers.</p>}
      </section>
      {customers?.length > 0 && (
        <section className="app-panel customer-panel">
          <h2>Search results</h2>
          <div className="table-scroll" tabIndex="0" role="region" aria-label="Customer search results">
            <table className="loans-table record-table">
              <thead><tr><th scope="col">Customer ID</th><th scope="col">Name</th><th scope="col">Mobile</th><th scope="col">Details</th></tr></thead>
              <tbody>
                {customers.map((customer) => (
                  <tr key={customer.customerId}>
                    <th scope="row">{customer.customerId}</th>
                    <td className="table-description">{customer.name}</td>
                    <td>{customer.mobile}</td>
                    <td><Link to={'/customers/' + customer.customerId} aria-label={'View customer ' + customer.customerId}>View</Link></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </>
  );
}
