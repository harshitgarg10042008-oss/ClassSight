'use client';

import { type FormEvent, useCallback, useEffect, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { api, type AdminStudent, type ExternalApiKey, type GuardianLink, type PortalClaim, type PortalUser, type WebhookDelivery, type WebhookEndpoint } from '@/lib/api';

const EVENTS = ['attendance.finalized', 'attendance.overridden', 'student.consent_withdrawn'];

export default function AdminIntegrationsPage() {
  const [claims, setClaims] = useState<PortalClaim[]>([]);
  const [users, setUsers] = useState<PortalUser[]>([]);
  const [students, setStudents] = useState<AdminStudent[]>([]);
  const [links, setLinks] = useState<GuardianLink[]>([]);
  const [webhooks, setWebhooks] = useState<WebhookEndpoint[]>([]);
  const [keys, setKeys] = useState<ExternalApiKey[]>([]);
  const [deliveries, setDeliveries] = useState<Record<number, WebhookDelivery[]>>({});
  const [selectedEvents, setSelectedEvents] = useState<string[]>([EVENTS[0]]);
  const [selectedScopes, setSelectedScopes] = useState<string[]>(['read:students']);
  const [parentUserId, setParentUserId] = useState('');
  const [studentId, setStudentId] = useState('');
  const [relation, setRelation] = useState('Guardian');
  const [parentEmail, setParentEmail] = useState('');
  const [keyName, setKeyName] = useState('');
  const [webhookName, setWebhookName] = useState('');
  const [webhookUrl, setWebhookUrl] = useState('');
  const [newSecret, setNewSecret] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true); setError('');
    try {
      const [claimRows, userRows, studentRows, linkRows, webhookRows, keyRows] = await Promise.all([
        api.adminPortalClaims(), api.adminPortalUsers(), api.adminListStudents(),
        api.adminGuardianLinks(), api.adminWebhooks(), api.adminExternalApiKeys(),
      ]);
      setClaims(claimRows); setUsers(userRows); setStudents(studentRows);
      setLinks(linkRows); setWebhooks(webhookRows); setKeys(keyRows);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to load integrations.');
    } finally { setLoading(false); }
  }, []);

  useEffect(() => { load(); }, [load]);

  async function submitParentInvite(event: FormEvent) {
    event.preventDefault(); setError(''); setNotice('');
    try {
      await api.adminCreateInvite(parentEmail.trim(), 'PARENT', Number(studentId), relation);
      setParentEmail('');
      setNotice('Parent invitation sent. The account will be linked after invite acceptance.');
      await load();
    } catch (reason) { setError(reason instanceof Error ? reason.message : 'Unable to send parent invitation.'); }
  }

  async function createLink(event: FormEvent) {
    event.preventDefault(); setError(''); setNotice('');
    try {
      await api.adminCreateGuardianLink({
        parentUserId: Number(parentUserId), studentId: Number(studentId), relation,
        guardianConsentRecorded: false,
      });
      setNotice('Guardian link saved.');
      await load();
    } catch (reason) { setError(reason instanceof Error ? reason.message : 'Unable to create guardian link.'); }
  }

  async function reviewClaim(claim: PortalClaim, approve: boolean) {
    setError(''); setNotice('');
    try {
      if (approve) await api.adminApprovePortalClaim(claim.id);
      else await api.adminRejectPortalClaim(claim.id);
      setNotice(`Claim ${claim.id} ${approve ? 'approved' : 'rejected'}.`);
      await load();
    } catch (reason) { setError(reason instanceof Error ? reason.message : 'Unable to update claim.'); }
  }

  async function createWebhook(event: FormEvent) {
    event.preventDefault(); setError(''); setNotice(''); setNewSecret('');
    try {
      const created = await api.adminCreateWebhook({ name: webhookName.trim(), url: webhookUrl.trim(), events: selectedEvents });
      setNewSecret(created.secret);
      setNotice('Webhook endpoint created. Copy the signing secret now; it is not shown again.');
      setWebhookName(''); setWebhookUrl('');
      await load();
    } catch (reason) { setError(reason instanceof Error ? reason.message : 'Unable to create webhook.'); }
  }

  async function toggleWebhook(endpoint: WebhookEndpoint) {
    try { await api.adminUpdateWebhook(endpoint.id, !endpoint.active); await load(); }
    catch (reason) { setError(reason instanceof Error ? reason.message : 'Unable to update webhook.'); }
  }

  async function loadDeliveries(id: number) {
    try {
      const recent = await api.adminWebhookDeliveries(id);
      setDeliveries((old) => ({ ...old, [id]: recent }));
    }
    catch (reason) { setError(reason instanceof Error ? reason.message : 'Unable to load delivery log.'); }
  }

  async function createKey(event: FormEvent) {
    event.preventDefault(); setError(''); setNotice(''); setNewSecret('');
    try {
      const created = await api.adminCreateExternalApiKey(keyName.trim(), selectedScopes);
      setNewSecret(created.key);
      setKeyName('');
      setNotice('API key created. Copy it now; only the prefix is stored for future display.');
      await load();
    } catch (reason) { setError(reason instanceof Error ? reason.message : 'Unable to create API key.'); }
  }

  function toggleSelection(value: string, selected: string[], setter: (next: string[]) => void) {
    setter(selected.includes(value) ? selected.filter((item) => item !== value) : [...selected, value]);
  }

  return (
    <PageLayout title="Portal and integrations" crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Portal and integrations' }]}>
      {error && <div className="cs-banner cs-banner-error" role="alert" style={{ marginBottom: 16 }}>{error}</div>}
      {notice && <div className="cs-banner cs-banner-success" role="status" style={{ marginBottom: 16 }}>{notice}</div>}
      {newSecret && <div className="section-card" role="alert" style={{ marginBottom: 16 }}>
        <strong>Secret shown once</strong><p>Copy it into your secure secret manager. Do not share it in tickets or source control.</p>
        <code style={{ display: 'block', overflowWrap: 'anywhere', userSelect: 'all' }}>{newSecret}</code>
        <button className="cs-button button-outline" type="button" onClick={() => setNewSecret('')} style={{ marginTop: 10 }}>Dismiss</button>
      </div>}
      {loading && <p role="status">Loading tenant integration settings…</p>}

      <section className="section-card" style={{ marginBottom: 20 }}>
        <div className="section-head"><div><span className="eyebrow">Student portal</span><h2>Student account claims</h2></div></div>
        {!claims.length ? <p className="hint">No account claims are waiting for review.</p> : <div className="table-wrap">
          <table><thead><tr><th>Username</th><th>Email</th><th>Roll number</th><th>Requested</th><th>Actions</th></tr></thead>
            <tbody>{claims.filter((claim) => claim.status === 'PENDING').map((claim) => <tr key={claim.id}>
              <td>{claim.username}</td><td>{claim.email}</td><td>{claim.rollNumber}</td><td>{new Date(claim.requestedAt).toLocaleString()}</td>
              <td><button className="cs-button button-primary" type="button" onClick={() => reviewClaim(claim, true)}>Approve</button>{' '}
                <button className="cs-button button-outline" type="button" onClick={() => reviewClaim(claim, false)}>Reject</button></td>
            </tr>)}</tbody></table>
        </div>}
      </section>

      <section className="section-card" style={{ marginBottom: 20 }}>
        <div className="section-head"><div><span className="eyebrow">Guardian links</span><h2>Invite parent or link an existing account</h2></div></div>
        <form onSubmit={submitParentInvite} className="portal-form">
          <h3>Invite a new parent</h3>
          <label>Parent email<input type="email" value={parentEmail} onChange={(event) => setParentEmail(event.target.value)} required /></label>
          <label>Student<select value={studentId} onChange={(event) => setStudentId(event.target.value)} required>
            <option value="">Select a student</option>{students.map((student) => <option key={student.id} value={student.id}>{student.rollNumber} — {student.name}</option>)}
          </select></label>
          <label>Relationship<input value={relation} onChange={(event) => setRelation(event.target.value)} maxLength={40} required /></label>
          <button className="cs-button button-primary" type="submit" disabled={!studentId}>Send parent invite</button>
        </form>
        <form onSubmit={createLink} className="portal-form">
          <h3>Link an existing parent account</h3>
          <label>Parent account<select value={parentUserId} onChange={(event) => setParentUserId(event.target.value)} required>
            <option value="">Select a parent</option>{users.filter((user) => user.role === 'PARENT').map((parent) =>
              <option key={parent.id} value={parent.id}>{parent.username} — {parent.email}</option>)}
          </select></label>
          <label>Student<select value={studentId} onChange={(event) => setStudentId(event.target.value)} required>
            <option value="">Select a student</option>{students.map((student) => <option key={student.id} value={student.id}>{student.rollNumber} — {student.name}</option>)}
          </select></label>
          <button className="cs-button button-outline" type="submit" disabled={!parentUserId || !studentId}>Create link</button>
        </form>
        <div className="table-wrap"><table><thead><tr><th>Parent</th><th>Student</th><th>Relation</th><th>Verified</th><th>Action</th></tr></thead>
          <tbody>{links.map((link) => <tr key={link.id}><td>{link.parentUsername} ({link.parentEmail})</td>
            <td>{link.studentName} ({link.rollNumber})</td><td>{link.relation}</td><td>{link.verifiedAt ? 'Yes' : 'No'}</td>
            <td><button className="cs-button button-outline" type="button" onClick={async () => { await api.adminDeleteGuardianLink(link.id); await load(); }}>Unlink</button></td>
          </tr>)}</tbody></table></div>
      </section>

      <section className="section-card" style={{ marginBottom: 20 }}>
        <div className="section-head"><div><span className="eyebrow">Outbound webhooks</span><h2>Endpoint management</h2></div></div>
        <form onSubmit={createWebhook} className="portal-form">
          <label>Name<input value={webhookName} onChange={(event) => setWebhookName(event.target.value)} required maxLength={120} /></label>
          <label>HTTPS endpoint URL<input type="url" value={webhookUrl} onChange={(event) => setWebhookUrl(event.target.value)} required placeholder="https://integrations.example.test/events" /></label>
          <fieldset><legend>Events</legend>{EVENTS.map((name) => <label key={name} className="portal-check">
            <input type="checkbox" checked={selectedEvents.includes(name)} onChange={() => toggleSelection(name, selectedEvents, setSelectedEvents)} />{name}
          </label>)}</fieldset>
          <button className="cs-button button-primary" type="submit" disabled={!selectedEvents.length}>Create endpoint</button>
        </form>
        {webhooks.map((endpoint) => <div key={endpoint.id} className="portal-integration-row">
          <div><strong>{endpoint.name}</strong> · {endpoint.url}<div className="hint">{endpoint.events.join(', ')} · {endpoint.active ? 'Active' : 'Paused'}</div></div>
          <div className="portal-actions">
            <button className="cs-button button-outline" type="button" onClick={() => toggleWebhook(endpoint)}>{endpoint.active ? 'Pause' : 'Enable'}</button>
            <button className="cs-button button-outline" type="button" onClick={async () => { await api.adminPingWebhook(endpoint.id); setNotice('Test delivery queued.'); }}>Test ping</button>
            <button className="cs-button button-outline" type="button" onClick={async () => { const result = await api.adminRotateWebhookSecret(endpoint.id); setNewSecret(result.secret); setNotice('Copy the rotated secret now.'); }}>Rotate secret</button>
            <button className="cs-button button-outline" type="button" onClick={() => loadDeliveries(endpoint.id)}>Delivery log</button>
            <button className="cs-button button-outline" type="button" onClick={async () => { await api.adminDeleteWebhook(endpoint.id); await load(); }}>Delete</button>
          </div>
          {deliveries[endpoint.id] && <DataTable rows={deliveries[endpoint.id] as unknown as Record<string, unknown>[]} columns={['event', 'status', 'attempts', 'responseCode', 'nextRetryAt', 'createdAt']} />}
        </div>)}
      </section>

      <section className="section-card">
        <div className="section-head"><div><span className="eyebrow">Server-to-server</span><h2>External API keys</h2></div></div>
        <form onSubmit={createKey} className="portal-form">
          <label>Key name<input value={keyName} onChange={(event) => setKeyName(event.target.value)} required maxLength={120} /></label>
          <fieldset><legend>Read scopes</legend>{['read:students', 'read:attendance'].map((scope) => <label key={scope} className="portal-check">
            <input type="checkbox" checked={selectedScopes.includes(scope)} onChange={() => toggleSelection(scope, selectedScopes, setSelectedScopes)} />{scope}
          </label>)}</fieldset>
          <button className="cs-button button-primary" type="submit" disabled={!selectedScopes.length}>Create API key</button>
        </form>
        <div className="table-wrap"><table><thead><tr><th>Name</th><th>Prefix</th><th>Scopes</th><th>Last used</th><th>Status</th><th>Action</th></tr></thead>
          <tbody>{keys.map((key) => <tr key={key.id}><td>{key.name}</td><td><code>{key.prefix}…</code></td><td>{key.scopes.join(', ')}</td>
            <td>{key.lastUsedAt ? new Date(key.lastUsedAt).toLocaleString() : 'Never'}</td><td>{key.revokedAt ? 'Revoked' : 'Active'}</td>
            <td>{!key.revokedAt && <button className="cs-button button-outline" type="button" onClick={async () => { await api.adminRevokeExternalApiKey(key.id); await load(); }}>Revoke</button>}</td>
          </tr>)}</tbody></table></div>
      </section>
    </PageLayout>
  );
}

function DataTable({ rows, columns }: { rows: Record<string, unknown>[]; columns: string[] }) {
  return <div className="table-wrap"><table><thead><tr>{columns.map((column) => <th key={column}>{column}</th>)}</tr></thead>
    <tbody>{rows.map((row, index) => <tr key={String(row.id ?? index)}>{columns.map((column) => <td key={column}>{String(row[column] ?? '—')}</td>)}</tr>)}</tbody>
  </table></div>;
}
