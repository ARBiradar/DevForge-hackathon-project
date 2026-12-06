import React, { useEffect, useRef, useState } from 'react';
import {
  Activity,
  BarChart3,
  CheckCircle2,
  Download,
  FileCode2,
  FolderGit2,
  LogOut,
  Play,
  RefreshCw,
  ShieldAlert,
  Trash2,
} from 'lucide-react';
import {
  api,
  ChallengeTaskItem,
  MetricsSummary,
  PipelineRunItem,
  RepositoryItem,
  setUnauthorizedHandler,
  UserSession,
} from './api';

type NavTab = 'repos' | 'runs' | 'tasks' | 'metrics';

function DiffViewer({ diff }: { diff: string }) {
  if (!diff) return <p style={{ color: '#94a3b8' }}>No patch generated.</p>;
  return (
    <pre className="diff-box" aria-label="Patch diff">
      {diff.split('\n').map((line, i) => {
        const cls = line.startsWith('+') && !line.startsWith('+++')
          ? 'diff-add'
          : line.startsWith('-') && !line.startsWith('---')
            ? 'diff-del'
            : line.startsWith('@@')
              ? 'diff-hunk'
              : '';
        return (
          <span key={i} className={cls}>
            {line}
          </span>
        );
      })}
    </pre>
  );
}

function safeParseJson<T>(raw: string | null | undefined, fallback: T): T {
  if (!raw) return fallback;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export default function App() {
  const [session, setSession] = useState<UserSession | null>(null);
  const explicitAuthRef = useRef(false);
  const [username, setUsername] = useState('admin');
  const [password, setPassword] = useState('');
  const [tab, setTab] = useState<NavTab>('repos');
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);

  const [repos, setRepos] = useState<RepositoryItem[]>([]);
  const [selectedRepo, setSelectedRepo] = useState<RepositoryItem | null>(null);
  const [runs, setRuns] = useState<PipelineRunItem[]>([]);
  const [selectedRunDetail, setSelectedRunDetail] = useState<Record<string, unknown> | null>(null);
  const [tasks, setTasks] = useState<ChallengeTaskItem[]>([]);
  const [selectedTaskDetail, setSelectedTaskDetail] = useState<Record<string, unknown> | null>(null);
  const [metrics, setMetrics] = useState<MetricsSummary | null>(null);
  const [benchmarks, setBenchmarks] = useState<Record<string, unknown>[]>([]);

  // Forms & filters
  const [gitUrl, setGitUrl] = useState('');
  const [branch, setBranch] = useState('');
  const [runRepoId, setRunRepoId] = useState('');
  const [taskCount, setTaskCount] = useState(4);
  const [budgetCap, setBudgetCap] = useState(5.0);
  const [mutationThreshold, setMutationThreshold] = useState(70);
  const [similarityThreshold, setSimilarityThreshold] = useState(0.8);
  const [filterState, setFilterState] = useState('');
  const [filterType, setFilterType] = useState('');
  const [filterDiff, setFilterDiff] = useState('');
  const [showLogs, setShowLogs] = useState(false);

  const refreshAll = async (tok: string) => {
    setLoading(true);
    setError(null);
    try {
      const [r, rn, tk, mt, bm] = await Promise.all([
        api.listRepos(tok),
        api.listRuns(tok),
        api.listTasks(tok, { state: filterState, type: filterType, difficulty: filterDiff }),
        api.getMetrics(tok),
        api.listBenchmarks(tok),
      ]);
      setRepos(r);
      setRuns(rn);
      setTasks(tk);
      setMetrics(mt);
      setBenchmarks(bm);
      if (!runRepoId && r.length > 0) setRunRepoId(r[0].id);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to load data');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setSession(null);
      setError('Session expired. Please sign in again.');
    });
    api.getSession()
      .then((s) => {
        if (!explicitAuthRef.current) setSession(s);
      })
      .catch(() => {
        if (!explicitAuthRef.current) setSession(null);
      });
    return () => setUnauthorizedHandler(null);
  }, []);

  useEffect(() => {
    if (session) {
      refreshAll('');
    }
  }, [session, filterState, filterType, filterDiff]);

  // Poll every 5 seconds while a pipeline run is RUNNING (FR-072, FR-075)
  useEffect(() => {
    if (!session) return;
    const hasActive = runs.some((r) => r.status === 'RUNNING');
    if (!hasActive) return;
    const id = setInterval(() => refreshAll(''), 5000);
    return () => clearInterval(id);
  }, [session, runs]);

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    explicitAuthRef.current = true;
    setLoading(true);
    setError(null);
    try {
      const user = await api.login(username, password);
      setPassword('');
      setSession({ username: user.username, role: user.role });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Login failed');
    } finally {
      setLoading(false);
    }
  };

  const handleLogout = async () => {
    explicitAuthRef.current = true;
    try {
      await api.logout();
    } catch {
      // ignore logout transport error while clearing client view
    }
    setSession(null);
    setSelectedRepo(null);
    setSelectedRunDetail(null);
    setSelectedTaskDetail(null);
  };

  if (!session) {
    return (
      <main className="login-shell">
        <form className="login-card" onSubmit={handleLogin}>
          <div className="brand">
            <FileCode2 size={24} /> DevForge Platform
          </div>
          <p style={{ color: '#94a3b8', marginTop: 0, fontSize: '0.9rem' }}>
            Sign in with your Challenge Author or Admin credentials.
          </p>
          {error && <div className="error-banner" role="alert">{error}</div>}
        {statusMsg && (
          <div className="card" role="status" style={{ borderColor: 'var(--primary)', marginBottom: '1rem' }}>
            {statusMsg}
          </div>
        )}
          <label htmlFor="username" style={{ display: 'block', marginBottom: 4 }}>Username</label>
          <input id="username" value={username} onChange={(e) => setUsername(e.target.value)} required />
          <label htmlFor="password" style={{ display: 'block', marginTop: 12, marginBottom: 4 }}>Password</label>
          <input
            id="password"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />
          <button className="btn" type="submit" disabled={loading} style={{ width: '100%', marginTop: 16, justifyContent: 'center' }}>
            {loading ? 'Signing in...' : 'Sign In'}
          </button>
        </form>
      </main>
    );
  }

  const token = '';

  return (
    <div className="app-shell">
      <aside className="sidebar" aria-label="Primary Navigation">
        <div className="brand">
          <FileCode2 size={22} /> DevForge
        </div>
        <button className={`nav-btn ${tab === 'repos' ? 'active' : ''}`} onClick={() => setTab('repos')}>
          <FolderGit2 size={16} /> Repositories
        </button>
        <button className={`nav-btn ${tab === 'runs' ? 'active' : ''}`} onClick={() => setTab('runs')}>
          <Activity size={16} /> Runs & Progress
        </button>
        <button className={`nav-btn ${tab === 'tasks' ? 'active' : ''}`} onClick={() => setTab('tasks')}>
          <CheckCircle2 size={16} /> Challenges ({tasks.length})
        </button>
        <button className={`nav-btn ${tab === 'metrics' ? 'active' : ''}`} onClick={() => setTab('metrics')}>
          <BarChart3 size={16} /> Metrics & Benchmarks
        </button>
        <div style={{ marginTop: 'auto', paddingTop: '1rem', borderTop: '1px solid var(--border)' }}>
          <div style={{ fontSize: '0.8rem', color: 'var(--muted)', marginBottom: 8 }}>
            Signed in as <strong>{session.username}</strong> ({session.role})
          </div>
          <button className="btn btn-secondary" onClick={handleLogout} style={{ width: '100%', justifyContent: 'center' }}>
            <LogOut size={14} /> Logout
          </button>
        </div>
      </aside>

      <main className="main-content">
        <div className="row" style={{ justifyContent: 'space-between', marginBottom: '1rem' }}>
          <h1 style={{ margin: 0, fontSize: '1.35rem' }}>
            {tab === 'repos' && 'Repositories'}
            {tab === 'runs' && 'Pipeline Runs & Live Progress'}
            {tab === 'tasks' && 'Challenge Tasks'}
            {tab === 'metrics' && 'Platform Metrics & Repeatability Benchmarks'}
          </h1>
          <button className="btn btn-secondary" onClick={() => refreshAll(token)} disabled={loading}>
            <RefreshCw size={14} /> {loading ? 'Refreshing...' : 'Refresh'}
          </button>
        </div>

        {error && <div className="error-banner" role="alert">{error}</div>}
        {statusMsg && (
          <div className="card" role="status" style={{ borderColor: 'var(--primary)', marginBottom: '1rem' }}>
            {statusMsg}
          </div>
        )}

        {tab === 'repos' && (
          <>
            <div className="card">
              <h2 style={{ marginTop: 0, fontSize: '1rem' }}>Ingest Repository</h2>
              <div className="row">
                <input
                  aria-label="Git repository URL"
                  placeholder="https://github.com/org/repo or approved local fixture path"
                  value={gitUrl}
                  onChange={(e) => setGitUrl(e.target.value)}
                  style={{ flex: 2 }}
                />
                <input
                  aria-label="Branch"
                  placeholder="Branch (optional)"
                  value={branch}
                  onChange={(e) => setBranch(e.target.value)}
                  style={{ flex: 1 }}
                />
                <button
                  className="btn"
                  disabled={submitting || !gitUrl.trim()}
                  onClick={async () => {
                    if (submitting) return;
                    setSubmitting(true);
                    try {
                      setError(null);
                      setStatusMsg(null);
                      const r = await api.ingestGit(token, gitUrl, branch);
                      setGitUrl('');
                      await api.analyzeRepo(token, r.id);
                      setStatusMsg(`Repository "${r.name}" ingested and analyzed.`);
                      await refreshAll(token);
                    } catch (e) {
                      setError(e instanceof Error ? e.message : 'Ingest failed');
                    } finally {
                      setSubmitting(false);
                    }
                  }}
                >
                  {submitting ? 'Working...' : 'Ingest & Analyze'}
                </button>
              </div>
              <div className="row" style={{ marginTop: 10 }}>
                <label style={{ fontSize: '0.85rem', color: 'var(--muted)' }}>
                  Or upload ZIP (&le;100 MB):
                  <input
                    type="file"
                    accept=".zip"
                    disabled={submitting}
                    style={{ width: 'auto', marginLeft: 8 }}
                    onChange={async (e) => {
                      const f = e.target.files?.[0];
                      e.target.value = '';
                      if (!f || submitting) return;
                      setSubmitting(true);
                      try {
                        setError(null);
                        setStatusMsg(null);
                        const r = await api.ingestZip(token, f);
                        await api.analyzeRepo(token, r.id);
                        setStatusMsg(`Repository "${r.name}" uploaded and analyzed.`);
                        await refreshAll(token);
                      } catch (err) {
                        setError(err instanceof Error ? err.message : 'ZIP upload failed');
                      } finally {
                        setSubmitting(false);
                      }
                    }}
                  />
                </label>
              </div>
            </div>

            <div className="card">
              {repos.length === 0 ? (
                <p style={{ color: 'var(--muted)' }}>No repositories ingested yet. Submit a GitHub URL or ZIP above.</p>
              ) : (
                <table>
                  <thead>
                    <tr>
                      <th>Repository</th>
                      <th>Stack</th>
                      <th>License</th>
                      <th>Baseline</th>
                      <th>Status</th>
                      <th>Tasks</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {repos.map((r) => (
                      <tr key={r.id}>
                        <td>
                          <strong>{r.name}</strong>
                          <div style={{ fontSize: '0.78rem', color: 'var(--muted)' }}>{r.commitHash.slice(0, 10)}</div>
                        </td>
                        <td>{r.language || '-'} / {r.framework || '-'}</td>
                        <td>
                          <span className={`badge ${r.licenseWarning ? 'badge-WARN' : 'badge-PASS'}`}>
                            {r.licenseSpdx || 'UNKNOWN'}
                          </span>
                          {r.licenseWarning && <ShieldAlert size={13} style={{ marginLeft: 4, verticalAlign: 'middle' }} />}
                        </td>
                        <td>{r.baselinePassed} pass / {r.baselineFailed} fail ({r.coveragePercent}%)</td>
                        <td>
                          <span className={`badge badge-${r.status}`}>{r.status}</span>
                          {r.rejectionReason && (
                            <div style={{ fontSize: '0.76rem', color: '#f87171', marginTop: 4 }}>{r.rejectionReason}</div>
                          )}
                        </td>
                        <td>{JSON.stringify(r.taskCountsByState || {})}</td>
                        <td className="row">
                          <button
                            className="btn btn-secondary"
                            onClick={async () => {
                              try {
                                setError(null);
                                setSelectedRepo(await api.getRepo(token, r.id));
                              } catch (e) {
                                setError(e instanceof Error ? e.message : 'Failed to load repository details');
                              }
                            }}
                          >
                            Details
                          </button>
                          <button
                            className="btn"
                            disabled={r.status !== 'ANALYZED'}
                            onClick={() => {
                              setRunRepoId(r.id);
                              setTab('runs');
                            }}
                          >
                            <Play size={13} /> Run
                          </button>
                          {session.role === 'ADMIN' && (
                            <button
                              className="btn btn-danger"
                              aria-label={`Delete ${r.name}`}
                              disabled={submitting}
                              onClick={async () => {
                                if (submitting) return;
                                setSubmitting(true);
                                try {
                                  setError(null);
                                  await api.deleteRepo(token, r.id);
                                  if (selectedRepo?.id === r.id) setSelectedRepo(null);
                                  setStatusMsg(`Deleted repository "${r.name}".`);
                                  await refreshAll(token);
                                } catch (e) {
                                  setError(e instanceof Error ? e.message : 'Failed to delete repository');
                                } finally {
                                  setSubmitting(false);
                                }
                              }}
                            >
                              <Trash2 size={13} />
                            </button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>

            {selectedRepo && (
              <div className="card">
                <h2 style={{ marginTop: 0, fontSize: '1rem' }}>Repository Code Map: {selectedRepo.name}</h2>
                <p style={{ color: 'var(--muted)', fontSize: '0.85rem' }}>
                  Lines: {selectedRepo.lineCount} | Commit: {selectedRepo.commitHash} | Build: {selectedRepo.status}
                </p>
                <div className="diff-box">
                  {JSON.stringify(safeParseJson(selectedRepo.codeMapJson, {}), null, 2)}
                </div>
              </div>
            )}
          </>
        )}

        {tab === 'runs' && (
          <>
            <div className="card">
              <h2 style={{ marginTop: 0, fontSize: '1rem' }}>Configure & Launch Pipeline Run</h2>
              <div className="grid-4">
                <div>
                  <label>Repository</label>
                  <select value={runRepoId} onChange={(e) => setRunRepoId(e.target.value)}>
                    {repos.map((r) => (
                      <option key={r.id} value={r.id}>{r.name} ({r.status})</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label>Task Count</label>
                  <input type="number" min={1} max={20} value={taskCount} onChange={(e) => setTaskCount(Number(e.target.value))} />
                </div>
                <div>
                  <label>Budget Cap (USD)</label>
                  <input type="number" step="0.5" min={0.1} value={budgetCap} onChange={(e) => setBudgetCap(Number(e.target.value))} />
                </div>
                <div>
                  <label>Mutation / Similarity</label>
                  <div className="row">
                    <input type="number" value={mutationThreshold} onChange={(e) => setMutationThreshold(Number(e.target.value))} style={{ width: '48%' }} />
                    <input type="number" step="0.05" value={similarityThreshold} onChange={(e) => setSimilarityThreshold(Number(e.target.value))} style={{ width: '48%' }} />
                  </div>
                </div>
              </div>
              <button
                className="btn"
                disabled={!runRepoId || submitting}
                onClick={async () => {
                  if (submitting) return;
                  setSubmitting(true);
                  try {
                    setError(null);
                    setStatusMsg(null);
                    const created = await api.startRun(token, runRepoId, {
                      taskCount,
                      budgetCapUsd: budgetCap,
                      mutationThreshold,
                      similarityThreshold,
                    });
                    setStatusMsg(`Pipeline run ${created.id.slice(0, 8)} started.`);
                    await refreshAll(token);
                  } catch (e) {
                    setError(e instanceof Error ? e.message : 'Failed to start run');
                  } finally {
                    setSubmitting(false);
                  }
                }}
              >
                <Play size={14} /> {submitting ? 'Starting...' : 'Start Pipeline Run'}
              </button>
            </div>

            <div className="card">
              {runs.length === 0 ? (
                <p style={{ color: 'var(--muted)' }}>No pipeline runs recorded yet.</p>
              ) : (
                <table>
                  <thead>
                    <tr>
                      <th>Run ID</th>
                      <th>Provider / Model</th>
                      <th>Step</th>
                      <th>Status</th>
                      <th>Spend</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {runs.map((rn) => (
                      <tr key={rn.id}>
                        <td>{rn.id.slice(0, 8)}</td>
                        <td>{rn.llmProvider} / {rn.llmModel}</td>
                        <td>{rn.currentStep}</td>
                        <td><span className={`badge badge-${rn.status}`}>{rn.status}</span></td>
                        <td>${rn.totalCostUsd} / ${rn.budgetCapUsd}</td>
                        <td className="row">
                          <button
                            className="btn btn-secondary"
                            onClick={async () => {
                              try {
                                setError(null);
                                setSelectedRunDetail(await api.getRunDetail(token, rn.id));
                              } catch (e) {
                                setError(e instanceof Error ? e.message : 'Failed to inspect run');
                              }
                            }}
                          >
                            Inspect
                          </button>
                          {(rn.status === 'FAILED' || rn.status === 'AWAITING_APPROVAL') && (
                            <button
                              className="btn"
                              disabled={submitting}
                              onClick={async () => {
                                if (submitting) return;
                                setSubmitting(true);
                                try {
                                  setError(null);
                                  await api.resumeRun(token, rn.id);
                                  setStatusMsg(`Resumed run ${rn.id.slice(0, 8)}.`);
                                  await refreshAll(token);
                                } catch (e) {
                                  setError(e instanceof Error ? e.message : 'Failed to resume run');
                                } finally {
                                  setSubmitting(false);
                                }
                              }}
                            >
                              Resume
                            </button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>

            {selectedRunDetail && (
              <div className="card">
                <div className="row" style={{ justifyContent: 'space-between' }}>
                  <h2 style={{ margin: 0, fontSize: '1rem' }}>Run Telemetry & Logs</h2>
                  <button className="btn btn-secondary" onClick={() => setShowLogs(!showLogs)}>
                    {showLogs ? 'Collapse Logs' : 'Expand Logs'}
                  </button>
                </div>
                {showLogs && (
                  <pre className="diff-box" style={{ marginTop: 10 }}>
                    {((selectedRunDetail.run as PipelineRunItem)?.logsText) || 'No logs'}
                  </pre>
                )}
                <h3 style={{ fontSize: '0.92rem' }}>Pairwise Similarity Matrix</h3>
                <pre className="diff-box">
                  {JSON.stringify(selectedRunDetail.similarityEdges || [], null, 2)}
                </pre>
              </div>
            )}
          </>
        )}

        {tab === 'tasks' && (
          <>
            <div className="card row">
              <select aria-label="Filter state" value={filterState} onChange={(e) => setFilterState(e.target.value)} style={{ width: 180 }}>
                <option value="">All States</option>
                <option value="PUBLISHED">PUBLISHED</option>
                <option value="REJECTED">REJECTED</option>
                <option value="AWAITING_APPROVAL">AWAITING_APPROVAL</option>
                <option value="VALIDATING">VALIDATING</option>
              </select>
              <select aria-label="Filter type" value={filterType} onChange={(e) => setFilterType(e.target.value)} style={{ width: 180 }}>
                <option value="">All Types</option>
                <option value="FEATURE">FEATURE</option>
                <option value="BUG_FIX">BUG_FIX</option>
                <option value="CODE_IMPROVEMENT">CODE_IMPROVEMENT</option>
              </select>
              <select aria-label="Filter difficulty" value={filterDiff} onChange={(e) => setFilterDiff(e.target.value)} style={{ width: 180 }}>
                <option value="">All Difficulties</option>
                <option value="EASY">EASY</option>
                <option value="MEDIUM">MEDIUM</option>
                <option value="HARD">HARD</option>
              </select>
            </div>

            <div className="card">
              {tasks.length === 0 ? (
                <p style={{ color: 'var(--muted)' }}>No challenge tasks match the current filters.</p>
              ) : (
                <table>
                  <thead>
                    <tr>
                      <th>ID</th>
                      <th>Title</th>
                      <th>Type</th>
                      <th>Difficulty</th>
                      <th>Quality / Sim</th>
                      <th>State & Reason</th>
                      <th>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {tasks.map((t) => (
                      <tr key={t.id}>
                        <td>{t.externalTaskId}</td>
                        <td>{t.title}</td>
                        <td>{t.taskType}</td>
                        <td>{t.difficultyLabel} ({t.difficultyScore})</td>
                        <td>{t.qualityScore.toFixed(2)} / sim {t.maxSimilarityScore.toFixed(2)}</td>
                        <td>
                          <span className={`badge badge-${t.state}`}>{t.state}</span>
                          {t.rejectionReason && (
                            <div style={{ fontSize: '0.76rem', color: '#f87171', marginTop: 4 }}>{t.rejectionReason}</div>
                          )}
                        </td>
                        <td>
                          <button
                            className="btn btn-secondary"
                            onClick={async () => {
                              try {
                                setError(null);
                                setSelectedTaskDetail(await api.getTaskDetail(token, t.id, session.role === 'ADMIN'));
                              } catch (e) {
                                setError(e instanceof Error ? e.message : 'Failed to load task details');
                              }
                            }}
                          >
                            View Detail
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>

            {selectedTaskDetail && (() => {
              const task = selectedTaskDetail.task as ChallengeTaskItem;
              const sol = selectedTaskDetail.solution as { patchDiff?: string; hasReferencePatch?: boolean } | null;
              const suite = selectedTaskDetail.testSuite as { publicTestsJson?: string; hiddenTestsJson?: string | null; hiddenTestCount?: number } | null;
              const reports = (selectedTaskDetail.validationReports as Record<string, unknown>[]) || [];
              return (
                <div className="card">
                  <div className="row" style={{ justifyContent: 'space-between' }}>
                    <h2 style={{ margin: 0 }}>{task.externalTaskId}: {task.title}</h2>
                    <div className="row">
                      {session.role === 'ADMIN' && task.state === 'AWAITING_APPROVAL' && (
                        <>
                          <button
                            className="btn"
                            disabled={submitting}
                            onClick={async () => {
                              if (submitting) return;
                              setSubmitting(true);
                              try {
                                setError(null);
                                await api.approveTask(token, task.id, true);
                                setStatusMsg(`Approved ${task.externalTaskId}. Resume the run to execute.`);
                                setSelectedTaskDetail(await api.getTaskDetail(token, task.id, session.role === 'ADMIN'));
                                await refreshAll(token);
                              } catch (e) {
                                setError(e instanceof Error ? e.message : 'Approval failed');
                              } finally {
                                setSubmitting(false);
                              }
                            }}
                          >
                            Approve Task
                          </button>
                          <button
                            className="btn btn-danger"
                            disabled={submitting}
                            onClick={async () => {
                              if (submitting) return;
                              setSubmitting(true);
                              try {
                                setError(null);
                                await api.approveTask(token, task.id, false, 'Rejected in dashboard review');
                                setStatusMsg(`Rejected ${task.externalTaskId}.`);
                                setSelectedTaskDetail(await api.getTaskDetail(token, task.id, session.role === 'ADMIN'));
                                await refreshAll(token);
                              } catch (e) {
                                setError(e instanceof Error ? e.message : 'Rejection failed');
                              } finally {
                                setSubmitting(false);
                              }
                            }}
                          >
                            Reject Task
                          </button>
                        </>
                      )}
                      <button
                        className="btn btn-secondary"
                        onClick={async () => {
                          try {
                            const rep = await api.reproduceTask(token, task.id);
                            setSelectedTaskDetail(await api.getTaskDetail(token, task.id, session.role === 'ADMIN'));
                            setStatusMsg(`Reproduce ${task.externalTaskId}: overallPassed=${String(rep.overallPassed)}`);
                          } catch (e) {
                            setError(e instanceof Error ? e.message : 'Reproduce failed');
                          }
                        }}
                      >
                        Reproduce
                      </button>
                      {task.state === 'PUBLISHED' && (
                        <>
                          <button
                            className="btn"
                            onClick={async () => {
                              try {
                                setError(null);
                                await api.downloadZip(token, task.id, 'public');
                              } catch (e) {
                                setError(e instanceof Error ? e.message : 'Public ZIP download failed');
                              }
                            }}
                          >
                            <Download size={14} /> Public ZIP
                          </button>
                          {session.role === 'ADMIN' && (
                            <button
                              className="btn btn-secondary"
                              onClick={async () => {
                                try {
                                  setError(null);
                                  await api.downloadZip(token, task.id, 'full');
                                } catch (e) {
                                  setError(e instanceof Error ? e.message : 'Full ZIP download failed');
                                }
                              }}
                            >
                              <Download size={14} /> Full ZIP
                            </button>
                          )}
                        </>
                      )}
                    </div>
                  </div>
                  <p>{task.description}</p>
                  <div className="grid-2">
                    <div>
                      <h3>Acceptance Criteria</h3>
                      <ul>
                        {safeParseJson<string[]>(task.acceptanceCriteriaJson, []).map((c, i) => <li key={i}>{c}</li>)}
                      </ul>
                    </div>
                    <div>
                      <h3>Difficulty Components</h3>
                      <pre className="diff-box">{JSON.stringify(safeParseJson(task.difficultyComponentsJson, {}), null, 2)}</pre>
                    </div>
                  </div>
                  <h3>Reference Solution Patch</h3>
                  {session.role === 'ADMIN' ? (
                    <DiffViewer diff={sol?.patchDiff || ''} />
                  ) : (
                    <p style={{ color: '#94a3b8' }}>
                      {sol?.hasReferencePatch ? 'Reference solution validated and sealed (ADMIN review access required).' : 'Not generated yet.'}
                    </p>
                  )}
                  <h3>Validation Reports ({reports.length})</h3>
                  <pre className="diff-box">{JSON.stringify(reports, null, 2)}</pre>
                  <h3>Generated Tests</h3>
                  <pre className="diff-box">
                    {JSON.stringify({
                      publicTests: safeParseJson(suite?.publicTestsJson, []),
                      hiddenTestCount: suite?.hiddenTestCount ?? 0,
                      hiddenTests: session.role === 'ADMIN' ? safeParseJson(suite?.hiddenTestsJson, []) : '[SEALED - ADMIN REVIEW ONLY]',
                    }, null, 2)}
                  </pre>
                </div>
              );
            })()}
          </>
        )}

        {tab === 'metrics' && (
          <>
            {metrics ? (
              <>
                <div className="grid-4">
                  <div className="card">
                    <div className="stat-label">Published / Total Tasks</div>
                    <div className="stat-value">{metrics.publishedTasks} / {metrics.totalTasks}</div>
                  </div>
                  <div className="card">
                    <div className="stat-label">Validation Yield</div>
                    <div className="stat-value">{metrics.validationYieldPercent}%</div>
                  </div>
                  <div className="card">
                    <div className="stat-label">Avg Mutation Score</div>
                    <div className="stat-value">{metrics.averageMutationScore}%</div>
                  </div>
                  <div className="card">
                    <div className="stat-label">Avg Cost / Published</div>
                    <div className="stat-value">${metrics.averageCostPerPublishedTaskUsd}</div>
                  </div>
                </div>

                <div className="grid-2">
                  <div className="card">
                    <h2 style={{ marginTop: 0, fontSize: '1rem' }}>Task Type & Difficulty Distribution</h2>
                    {Object.entries(metrics.typeDistribution || {}).map(([k, v]) => (
                      <div key={k} style={{ marginBottom: 8 }}>
                        <div className="row" style={{ justifyContent: 'space-between', fontSize: '0.85rem' }}>
                          <span>{k}</span><span>{v}</span>
                        </div>
                        <div className="bar-track">
                          <div className="bar-fill" style={{ width: `${metrics.totalTasks ? (v * 100) / metrics.totalTasks : 0}%` }} />
                        </div>
                      </div>
                    ))}
                    <hr style={{ borderColor: 'var(--border)', margin: '1rem 0' }} />
                    {Object.entries(metrics.difficultyDistribution || {}).map(([k, v]) => (
                      <div key={k} style={{ marginBottom: 8 }}>
                        <div className="row" style={{ justifyContent: 'space-between', fontSize: '0.85rem' }}>
                          <span>{k}</span><span>{v}</span>
                        </div>
                        <div className="bar-track">
                          <div className="bar-fill" style={{ width: `${metrics.totalTasks ? (v * 100) / metrics.totalTasks : 0}%`, background: '#22c55e' }} />
                        </div>
                      </div>
                    ))}
                  </div>

                  <div className="card">
                    <h2 style={{ marginTop: 0, fontSize: '1rem' }}>Quality & Cost Evidence</h2>
                    <table>
                      <tbody>
                        <tr><td>Initial Build Success Rate</td><td>{metrics.initialBuildRatePercent}% ({metrics.initialBuildSuccessCount})</td></tr>
                        <tr><td>Duplicate Rate</td><td>{metrics.duplicateRatePercent}% ({metrics.duplicateTasks})</td></tr>
                        <tr><td>Regression Passing Reports</td><td>{metrics.regressionPassedReports} / {metrics.totalValidationReports}</td></tr>
                        <tr><td>Average Validation Duration</td><td>{metrics.averageValidationDurationMs} ms</td></tr>
                        <tr><td>Total LLM Spend</td><td>${metrics.totalLlmSpendUsd}</td></tr>
                      </tbody>
                    </table>
                    {session.role === 'ADMIN' && (
                      <button
                        className="btn"
                        style={{ marginTop: 12 }}
                        disabled={submitting || repos.filter((r) => r.status === 'ANALYZED').length === 0}
                        onClick={async () => {
                          if (submitting) return;
                          setSubmitting(true);
                          try {
                            setError(null);
                            const analyzed = repos.filter((r) => r.status === 'ANALYZED').map((r) => r.id);
                            await api.runBenchmark(token, {
                              name: 'Dashboard Cross-Repo Benchmark',
                              repositoryIds: analyzed,
                              repeatCount: 1,
                              taskCount: 3,
                            });
                            setStatusMsg('Cross-repo benchmark completed.');
                            await refreshAll(token);
                          } catch (e) {
                            setError(e instanceof Error ? e.message : 'Benchmark failed');
                          } finally {
                            setSubmitting(false);
                          }
                        }}
                      >
                        Run Cross-Repo Benchmark
                      </button>
                    )}
                  </div>
                </div>

                <div className="card">
                  <h2 style={{ marginTop: 0, fontSize: '1rem' }}>Benchmark Suites ({benchmarks.length})</h2>
                  <pre className="diff-box">{JSON.stringify(benchmarks, null, 2)}</pre>
                </div>
              </>
            ) : (
              <p style={{ color: 'var(--muted)' }}>Loading metrics...</p>
            )}
          </>
        )}
      </main>
    </div>
  );
}
