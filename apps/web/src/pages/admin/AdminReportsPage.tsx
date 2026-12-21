import { useEffect, useState } from "react";
import { Page } from "../../components/Page";
import api, { unwrap } from "../../lib/api";

type Report = {
  id: string;
  reason: string;
  description?: string | null;
  status: string;
  createdAt: string;
  reporter: { username: string };
  targetUser: { id: string; username: string; status: string };
};

export function AdminReportsPage() {
  const [reports, setReports] = useState<Report[]>([]);
  const [loading, setLoading] = useState(false);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [statusFilter, setStatusFilter] = useState<string>("OPEN");
  const [error, setError] = useState<string | null>(null);

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const { data } = await api.get("/admin/reports", { params: statusFilter ? { status: statusFilter } : {} });
      setReports(unwrap<{ items: Report[] }>(data).items ?? []);
    } catch {
      setReports([]);
      setError("Failed to load reports.");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, [statusFilter]);

  const updateReport = async (id: string, status: "UNDER_REVIEW" | "RESOLVED" | "DISMISSED") => {
    setBusyId(id);
    setError(null);
    try {
      await api.post(`/reports/${id}/update`, { status, resolution: `Marked ${status} by admin` });
      await load();
    } catch {
      setError("Failed to update report status.");
    } finally {
      setBusyId(null);
    }
  };

  const moderateUser = async (reportId: string, userId: string, status: "SUSPENDED" | "BANNED") => {
    if (!window.confirm(`${status === "BANNED" ? "Permanently ban" : "Suspend"} this user?`)) return;
    setBusyId(reportId);
    setError(null);
    try {
      await api.post(`/admin/users/${userId}/status`, { status, reason: `Action taken from report ${reportId}` });
      await api.post(`/reports/${reportId}/update`, { status: "RESOLVED", resolution: `User ${status}` });
      await load();
    } catch {
      setError("Failed to moderate user.");
    } finally {
      setBusyId(null);
    }
  };

  return (
    <Page title="Admin - Reports">
      <div className="mb-4 flex items-center justify-between gap-2">
        <h2 className="text-lg font-semibold">Reports</h2>
        <div className="flex items-center gap-2">
          <select className="input" value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="OPEN">Open</option>
            <option value="UNDER_REVIEW">Under Review</option>
            <option value="RESOLVED">Resolved</option>
            <option value="DISMISSED">Dismissed</option>
            <option value="">All</option>
          </select>
          <button className="btn-secondary" onClick={load} disabled={loading}>{loading ? "Loading..." : "Refresh"}</button>
        </div>
      </div>
      {error && <div className="mb-3 rounded bg-red-50 p-2 text-sm text-red-700">{error}</div>}
      <div className="space-y-2">
        {reports.length === 0 && <div className="card">No reports found.</div>}
        {reports.map((r) => (
          <div key={r.id} className="card space-y-2">
            <div className="flex items-center justify-between gap-2">
              <div>
                <div className="font-medium">
                  {r.reporter.username} → {r.targetUser.username}{" "}
                  <span className="text-xs text-gray-400">({r.targetUser.status})</span>
                </div>
                <div className="text-xs text-gray-500">{r.reason} · {r.status} · {new Date(r.createdAt).toLocaleString()}</div>
                {r.description && <div className="mt-1 text-xs text-gray-700">{r.description}</div>}
              </div>
              <span className={`rounded px-2 py-1 text-xs ${
                r.status === "OPEN" ? "bg-red-100 text-red-800" :
                r.status === "UNDER_REVIEW" ? "bg-yellow-100 text-yellow-800" :
                r.status === "RESOLVED" ? "bg-green-100 text-green-800" :
                "bg-gray-100 text-gray-800"
              }`}>{r.status}</span>
            </div>
            {(r.status === "OPEN" || r.status === "UNDER_REVIEW") && (
              <div className="flex flex-wrap gap-2 pt-1">
                {r.status === "OPEN" && (
                  <button className="btn-secondary text-xs" disabled={busyId === r.id} onClick={() => updateReport(r.id, "UNDER_REVIEW")}>
                    Mark Reviewing
                  </button>
                )}
                <button className="btn-secondary text-xs" disabled={busyId === r.id} onClick={() => updateReport(r.id, "RESOLVED")}>
                  Resolve
                </button>
                <button className="btn-secondary text-xs" disabled={busyId === r.id} onClick={() => updateReport(r.id, "DISMISSED")}>
                  Dismiss
                </button>
                <button className="btn-secondary text-xs text-amber-700" disabled={busyId === r.id} onClick={() => moderateUser(r.id, r.targetUser.id, "SUSPENDED")}>
                  Suspend User
                </button>
                <button className="btn-secondary text-xs text-red-700" disabled={busyId === r.id} onClick={() => moderateUser(r.id, r.targetUser.id, "BANNED")}>
                  Ban User
                </button>
              </div>
            )}
          </div>
        ))}
      </div>
    </Page>
  );
}
