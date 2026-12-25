import { type FormEvent, type ReactNode, useEffect, useState } from 'react';
import {
  ApiError, SESSION_EXPIRED_EVENT, createUser, getSession, listUsers, signIn, signOut,
  updateProfile, updateUserRole,
} from '../api';
import { ROLE_NAMES, SessionContext } from '../session';
import type { Account, AccountRole } from '../types';
import { ChipIcon } from './Icons';

function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : 'Something went wrong. Please try again.';
}

export function AuthGate({ children }: {
  children: (user: Account, onUserChange: (user: Account) => void, onSignOut: () => void) => ReactNode;
}) {
  const [user, setUser] = useState<Account | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  useEffect(() => {
    let active = true;
    getSession().then(account => {
      if (active) setUser(account);
    }).catch(error => {
      if (active && !(error instanceof ApiError && error.status === 401)) setError(errorMessage(error));
    }).finally(() => {
      if (active) setLoading(false);
    });
    function expireSession() {
      setUser(null);
      setError('');
      setNotice('Your session expired. Please sign in again.');
    }
    window.addEventListener(SESSION_EXPIRED_EVENT, expireSession);
    return () => {
      active = false;
      window.removeEventListener(SESSION_EXPIRED_EVENT, expireSession);
    };
  }, []);

  async function handleSignIn(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    setBusy(true);
    setError('');
    setNotice('');
    try {
      const account = await signIn(String(data.get('username')), String(data.get('password')));
      form.reset();
      setUser(account);
    } catch (error) {
      (form.elements.namedItem('password') as HTMLInputElement).value = '';
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  async function handleSignOut() {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      await signOut();
      setUser(null);
      setNotice('You have signed out.');
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  if (user) return (
    <SessionContext.Provider value={user}>
      {error && <div className="account-session-error" role="alert">{error}</div>}
      {children(user, setUser, handleSignOut)}
    </SessionContext.Provider>
  );

  return (
    <main className="account-login">
      <section className="panel account-panel" aria-labelledby="sign-in-title">
        <div className="brand"><div className="brand-mark"><ChipIcon size={20} /></div><h1>ElectroStock</h1></div>
        <h2 id="sign-in-title">Sign in to your workspace</h2>
        {loading ? <p role="status">Checking your session…</p> : (
          <form className="account-form" onSubmit={handleSignIn}>
            {error && <p className="alert error" role="alert">{error}</p>}
            {notice && <p role="status">{notice}</p>}
            <label>Username<input name="username" autoComplete="username" maxLength={80} required /></label>
            <label>Password<input name="password" type="password" autoComplete="current-password" maxLength={72} required /></label>
            <button disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
          </form>
        )}
      </section>
    </main>
  );
}

export function ProfileScreen({ user, onUserChange }: { user: Account; onUserChange: (user: Account) => void }) {
  const [displayName, setDisplayName] = useState(user.displayName);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [saved, setSaved] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    setSaved(false);
    setBusy(true);
    try {
      const profile = await updateProfile(displayName);
      onUserChange(profile);
      setDisplayName(profile.displayName);
      setSaved(true);
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="panel account-panel">
      <h3>Your profile</h3>
      <p>{user.username} · {ROLE_NAMES[user.role]}</p>
      <form className="account-form" onSubmit={submit}>
        <label>Display name<input required maxLength={80} value={displayName} onChange={event => setDisplayName(event.target.value)} /></label>
        <button disabled={busy || displayName === user.displayName}>Save profile</button>
        {error && <p className="alert error" role="alert">{error}</p>}
        {saved && <p role="status">Profile saved.</p>}
      </form>
    </section>
  );
}

function RoleOptions() {
  return Object.entries(ROLE_NAMES).map(([value, label]) => <option key={value} value={value}>{label}</option>);
}

export function UsersScreen({ currentUsername }: { currentUsername: string }) {
  const [users, setUsers] = useState<Account[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  useEffect(() => {
    let active = true;
    listUsers().then(result => { if (active) setUsers(result); })
      .catch(error => { if (active) setError(errorMessage(error)); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, []);

  async function submitUser(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    setBusy(true);
    setError('');
    setNotice('');
    try {
      const account = await createUser({
        username: String(data.get('username')),
        displayName: String(data.get('displayName')),
        password: String(data.get('password')),
        role: data.get('role') as AccountRole,
      });
      setUsers(previous => [...previous, account].sort((a, b) => a.username.localeCompare(b.username)));
      form.reset();
      setNotice(`Created ${account.username}.`);
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  async function changeRole(event: FormEvent<HTMLFormElement>, user: Account) {
    event.preventDefault();
    const role = new FormData(event.currentTarget).get('role') as AccountRole;
    if (role === user.role) return;
    setBusy(true);
    setError('');
    setNotice('');
    try {
      const updated = await updateUserRole(user.username, role);
      setUsers(previous => previous.map(account => account.username === updated.username ? updated : account));
      setNotice(`Updated the role for ${updated.username}.`);
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="panel account-panel">
      <h3>User and role management</h3>
      <p>Administrators manage users. Storekeepers manage inventory, procurement officers can record receipts, and requesters have read-only access.</p>
      {error && <p className="alert error" role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      <form className="account-form" onSubmit={submitUser}>
        <h4>Create an account</h4>
        <label>Username<input name="username" minLength={3} maxLength={40} required /></label>
        <label>Display name<input name="displayName" maxLength={80} required /></label>
        <label>Initial password<input name="password" type="password" autoComplete="new-password" minLength={12} maxLength={72} required /></label>
        <label>Role<select name="role" defaultValue="REQUESTER"><RoleOptions /></select></label>
        <button disabled={busy || loading}>Create user</button>
      </form>
      <h4>Existing accounts</h4>
      {loading ? <p role="status">Loading accounts…</p> : (
        <ul className="account-users">
          {users.map(user => (
            <li key={user.username}>
              <strong>{user.displayName}</strong> <span>({user.username})</span>
              {user.username === currentUsername || user.username === 'admin' ? <span>{ROLE_NAMES[user.role]}</span> : (
                <form className="account-role" onSubmit={event => changeRole(event, user)}>
                  <select key={user.role} name="role" aria-label={`Role for ${user.username}`} defaultValue={user.role}><RoleOptions /></select>
                  <button className="secondary" disabled={busy}>Save role</button>
                </form>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
