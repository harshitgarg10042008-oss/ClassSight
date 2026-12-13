export function StaticPage({ title, eyebrow, children }: { title: string; eyebrow?: string; children: React.ReactNode }) {
  return (
    <main id="main-content" className="static-shell">
      <div className="static-header"><div><span className="eyebrow">{eyebrow ?? 'ClassSight'}</span><h1>{title}</h1></div></div>
      {children}
    </main>
  );
}
