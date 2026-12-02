import { useState } from 'react';
import { Outlet } from 'react-router-dom';
import Navbar from './Navbar';
import Sidebar from './Sidebar';
import './layout.css';

export default function MainLayout() {
  const [menuOpen, setMenuOpen] = useState(false);

  return (
    <div className="app-layout">
      <Navbar menuOpen={menuOpen} onToggleMenu={() => setMenuOpen(!menuOpen)} />
      <Sidebar menuOpen={menuOpen} onNavigate={() => setMenuOpen(false)} />
      <main className="app-content">
        <Outlet />
      </main>
    </div>
  );
}
