import { redirect } from "react-router";

// 型別對應 docs/api.md
export type UnitRef = { id: string; name: string; color: string };
export type UnitType = "ADMINISTRATIVE" | "DEPARTMENT" | "STUDENT_ASSOCIATION" | "CLUB";
export type Unit = UnitRef & { type: UnitType; typeLabel: string; description: string; active: boolean };
export type EventStatus = "CANCELLED" | "ENDED" | "ONGOING" | "FULL" | "OPEN";
export type EventSummary = {
  id: string; title: string; unit: UnitRef; location: string; startTime: string; endTime: string;
  capacity: number; registered: number; checkedIn: number; remaining: number; creditHours: number | null;
  inviteOnly: boolean; status: EventStatus; statusLabel: string; category: string; categoryLabel: string;
  imageId: string | null; coverColor: string | null;
};
export type Category = { id: string; label: string };
/** 伺服器有設定哪些 AI 功能。 */
export type Ai = { text: boolean; image: boolean };
export type Announcement = { id: string; unit: UnitRef; title: string; body: string; showUntil: string; createdAt: string };
export type CoverLayout = "SPLIT" | "POSTER" | "CENTER";
export type EventDetail = EventSummary & {
  description: string; bannerId: string | null; coverLayout: CoverLayout; inviteCode: string | null; canManage: boolean; canRegister: boolean; canCancel: boolean;
  registration: { active: boolean; registeredAt: string; checkedInAt: string | null } | null;
  feedback: FeedbackState | null;
  certificate: CertificateState | null;
};
export type MenuItem = { key: "EXPLORE" | "MY_EVENTS" | "MANAGE" | "PROFILE"; label: string; path: string };
export type Me = {
  id: string; email: string; name: string | null; studentId: string | null;
  avatarId: string | null; bio: string; publicProfile: boolean; handle: string | null;
  needsWelcome: boolean; admin: boolean; menu: MenuItem[];
};
export type ProfileEvent = { id: string; title: string; unitName: string; startTime: string; creditHours: number | null; certificate: CertificateState | null };
export type Profile = {
  totalCount: number; totalHours: number; thisSemesterCount: number;
  semesters: { semester: string; count: number; hours: number; events: ProfileEvent[] }[];
  absent: ProfileEvent[];
};
export type PublicProfile = Omit<Profile, "absent"> & { id: string; handle: string | null; name: string; avatarId: string | null; bio: string };
export type CheckInResult = { name: string; studentId: string; avatarId: string | null; checkedInAt: string; checkedIn: number; registered: number };
export type Guest = {
  userId: string; studentId: string; name: string; avatarId: string | null; email: string; registeredAt: string;
  checkedInAt: string | null; checkInType: "QR" | "MANUAL" | null; checkInLabel: string | null;
};
export type QuestionType = "TEXT" | "SINGLE" | "MULTI" | "RATING";
export type Question = { type: QuestionType; title: string; required: boolean; options: string[] };
export type CertificateState = "AVAILABLE" | "NEEDS_FEEDBACK";
/** studentId 中間已遮住；報到被撤銷或活動取消時 valid 為 false。 */
export type Certificate = { code: string; issuedAt: string; valid: boolean; name: string; studentId: string; event: EventSummary; checkedInAt: string | null };
export type FeedbackState = "NOT_YET" | "OPEN" | "ANSWERED" | "CLOSED" | "NOT_ELIGIBLE";
export type FeedbackForm = { event: EventSummary; questions: Question[]; state: FeedbackState; stateLabel: string };
export type QuestionResult = { answered: number; counts: number[]; average: number | null; texts: string[] };
export type FeedbackReport = {
  event: EventDetail;
  survey: { questions: Question[]; locked: boolean; openedAt: string | null; closedAt: string | null; requiredForCertificate: boolean } | null;
  responses: number; eligible: number; results: QuestionResult[];
};
export type Problem = { status: number; detail: string; code?: string; errors?: string[]; result?: CheckInResult };

export class ApiError extends Error {
  constructor(readonly status: number, readonly problem: Problem) {
    super(problem.detail);
  }
}

function xsrfToken() {
  const m = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/);
  return m ? decodeURIComponent(m[1]) : "";
}

export async function api<T = void>(path: string, init: { method?: string; body?: unknown; signal?: AbortSignal } = {}): Promise<T> {
  const method = init.method ?? "GET";
  const headers: Record<string, string> = { Accept: "application/json" };
  let body: BodyInit | undefined;
  if (init.body instanceof FormData || init.body instanceof Blob) body = init.body;
  else if (init.body !== undefined) {
    body = JSON.stringify(init.body);
    headers["Content-Type"] = "application/json";
  }
  if (method !== "GET") headers["X-XSRF-TOKEN"] = xsrfToken();

  let res: Response;
  try {
    res = await fetch(path, { method, headers, body, signal: init.signal, credentials: "same-origin" });
  } catch (e) {
    if ((e as Error).name === "AbortError") throw e;
    throw new ApiError(0, { status: 0, detail: "連不上伺服器，請檢查網路後再試一次" });
  }
  if (res.ok) return (res.status === 204 ? undefined : await res.json()) as T;
  const problem: Partial<Problem> = res.headers.get("Content-Type")?.includes("json") ? await res.json() : {};
  // 沒預料到的錯誤（500 等）回應裡沒有 detail，畫面不能因此什麼都不顯示
  const detail = problem.detail ?? (res.status === 401 ? "請先登入" : "伺服器發生錯誤，請稍後再試");
  throw new ApiError(res.status, { ...problem, status: res.status, detail });
}

export const getSession = () => api<{ user: Me | null }>("/api/session");

function loginUrl(request: Request) {
  const url = new URL(request.url);
  return `/login?next=${encodeURIComponent(url.pathname + url.search)}`;
}

/** 需要登入的頁面：未登入去登入頁，還沒填姓名去 /welcome。 */
export async function requireUser(request: Request) {
  const { user } = await getSession();
  if (!user) throw redirect(loginUrl(request));
  if (user.needsWelcome) throw redirect(`/welcome?next=${encodeURIComponent(new URL(request.url).pathname)}`);
  return user;
}

/** loader 裡的 401（例如 session 過期）一律轉去登入。 */
export async function load<T>(request: Request, path: string): Promise<T> {
  try {
    return await api<T>(path, { signal: request.signal });
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) throw redirect(loginUrl(request));
    throw e;
  }
}

export type Failure = { error: string; errors?: string[] };

/** action 失敗時回給畫面顯示；401 轉去登入。 */
export function failure(e: unknown, request: Request): Failure {
  if (e instanceof ApiError) {
    if (e.status === 401) throw redirect(loginUrl(request));
    return { error: e.problem.detail, errors: e.problem.errors };
  }
  throw e;
}

/** 下一頁只接受站內路徑，避免 ?next= 被拿來導去別的網站。 */
export function safeNext(next: string | null) {
  return next && next.startsWith("/") && !next.startsWith("//") ? next : "/";
}
