import { StrictMode, useEffect, useRef, type CSSProperties } from "react";
import { createRoot } from "react-dom/client";
import { createBrowserRouter, isRouteErrorResponse, Link, NavLink, Outlet, redirect, ScrollRestoration, useLocation, useNavigation, useRouteError } from "react-router";
import { RouterProvider } from "react-router/dom";
import "./styles/app.css";
import { ApiError, getSession, requireUser } from "./api";
import { Icon, useMe } from "./ui";
import * as explore from "./routes/explore";
import * as auth from "./routes/auth";
import * as me from "./routes/me";
import * as scan from "./routes/scan";
import * as install from "./routes/install";

const manage = () => import("./routes/manage");
const admin = () => import("./routes/admin");
const feedback = () => import("./routes/feedback");

const GUEST_MENU = [{ key: "EXPLORE", label: "探索", path: "/" }, { key: "LOGIN", label: "登入", path: "/login" }] as const;
const TAB_ICONS = { EXPLORE: "explore", MY_EVENTS: "ticket", MANAGE: "manage", PROFILE: "profile", LOGIN: "profile" } as const;

function Shell() {
  const user = useMe();
  const menu = user && !user.needsWelcome ? user.menu : GUEST_MENU;
  const navigation = useNavigation();
  const { pathname } = useLocation();
  const first = useRef(true);

  // 換頁後把焦點移到新頁標題，讀螢幕軟體才知道到了哪裡
  useEffect(() => {
    if (first.current) { first.current = false; return; }
    // 新頁面自己 autoFocus 了欄位（例如驗證碼）就不搶
    if (document.querySelector("main")?.contains(document.activeElement)) return;
    const h1 = document.querySelector<HTMLElement>("main h1");
    if (h1) { h1.tabIndex = -1; h1.focus({ preventScroll: true }); }
  }, [pathname]);

  return (
    <>
      {navigation.state === "loading" && <div className="loading-bar" role="progressbar" aria-label="載入中" />}
      <a href="#main" className="skip">跳到內容</a>
      <header className="bar">
        <Link to="/" className="wordmark" viewTransition><img src="/icon.png" alt="" width="28" height="28" />KoiKoi</Link>
        <nav aria-label="主要" className="tabs" style={{ "--tabs": menu.length } as CSSProperties}>
          {menu.map((m) => (
            <NavLink key={m.key} to={m.path} end={m.path === "/"} viewTransition><Icon name={TAB_ICONS[m.key]} />{m.label}</NavLink>
          ))}
        </nav>
      </header>
      <main className="page" id="main">
        <Outlet />
      </main>
      <ScrollRestoration />
    </>
  );
}

function ErrorView() {
  const error = useRouteError();
  const status = error instanceof ApiError ? error.status : isRouteErrorResponse(error) ? error.status : 0;
  const text =
    status === 404 ? "找不到這個頁面" :
    status === 403 ? "你沒有權限看這個頁面" :
    error instanceof ApiError ? error.problem.detail : "發生錯誤，請重新整理再試一次";
  return (
    <section className="empty error">
      <h1>{text}</h1>
      <Link className="btn" to="/">回到探索</Link>
    </section>
  );
}

function Skeleton() {
  return (
    <main className="page" aria-busy="true">
      <div className="skeleton skeleton--head" />
      {[0, 1, 2].map((i) => <div key={i} className="skeleton skeleton--row" />)}
    </main>
  );
}

const router = createBrowserRouter([
  {
    id: "root",
    path: "/",
    loader: getSession,
    shouldRevalidate: ({ formMethod, defaultShouldRevalidate }) => !!formMethod && defaultShouldRevalidate,
    hydrateFallbackElement: <Skeleton />,
    errorElement: <ErrorView />,
    children: [
      {
        element: <Shell />,
        children: [
          {
            errorElement: <ErrorView />,
            children: [
              { index: true, loader: explore.exploreLoader, element: <explore.Explore /> },
              { path: "events/:id", loader: explore.eventLoader, action: explore.eventAction, element: <explore.EventPage /> },
              { path: "units/:id", loader: explore.unitLoader, element: <explore.UnitPage /> },
              { path: "users/:id", loader: me.userLoader, element: <me.UserPage /> },
              { path: "certificates/:code", loader: me.certificateLoader, element: <me.CertificatePage /> },
              { path: "login", action: auth.loginAction, element: <auth.Login /> },
              { path: "login/verify", action: auth.verifyAction, element: <auth.Verify /> },
              { path: "welcome", loader: auth.welcomeLoader, action: auth.welcomeAction, element: <auth.Welcome /> },
              { path: "install", element: <install.Install /> },
              {
                loader: ({ request }) => requireUser(request),
                children: [
                  { path: "me/events", loader: me.myEventsLoader, element: <me.MyEvents /> },
                  { path: "me/profile", loader: me.profileLoader, action: me.profileAction, element: <me.ProfilePage /> },
                  { path: "me/profile/edit", action: me.profileEditAction, element: <me.ProfileEdit /> },
                  { path: "events/:id/feedback", lazy: () => feedback().then((m) => ({ loader: m.formLoader, action: m.formAction, Component: m.Fill })) },
                  {
                    // 管理主控台：模組欄常駐，各模組的程式用到才下載
                    id: "manage",
                    path: "manage",
                    lazy: () => manage().then((m) => ({ loader: m.manageLoader, Component: m.Desk })),
                    children: [
                      {
                        errorElement: <ErrorView />,
                        children: [
                          { index: true, loader: () => redirect("/manage/events") },
                          { path: "events", lazy: () => manage().then((m) => ({ Component: m.Events })) },
                          { path: "events/new", lazy: () => manage().then((m) => ({ loader: m.newEventLoader, action: m.eventFormAction, Component: m.EventForm })) },
                          { path: "events/:id", lazy: () => manage().then((m) => ({ loader: m.guestsLoader, action: m.guestsAction, Component: m.ManageEvent })) },
                          { path: "events/:id/edit", lazy: () => manage().then((m) => ({ loader: m.editEventLoader, action: m.eventFormAction, Component: m.EventForm })) },
                          { path: "events/:id/feedback", lazy: () => feedback().then((m) => ({ loader: m.reportLoader, action: m.reportAction, Component: m.Report })) },
                          { path: "events/:id/feedback/edit", lazy: () => feedback().then((m) => ({ loader: m.editLoader, action: m.editAction, Component: m.Edit })) },
                          { path: "check-in", lazy: () => manage().then((m) => ({ Component: m.CheckIn })) },
                          { path: "announcements", lazy: () => import("./routes/announce") },
                          { path: "units", lazy: () => admin().then((m) => ({ loader: m.unitsLoader, action: m.unitsAction, Component: m.Units })) },
                          { path: "units/:id", lazy: () => admin().then((m) => ({ loader: m.unitLoader, action: m.unitAction, Component: m.UnitAdmin })) },
                        ],
                      },
                    ],
                  },
                ],
              },
            ],
          },
        ],
      },
      {
        loader: ({ request }) => requireUser(request),
        errorElement: <ErrorView />,
        children: [
          { path: "me/ticket", element: <me.Ticket /> },
          { path: "manage/events/:id/scan", loader: scan.scanLoader, element: <scan.Scan /> },
        ],
      },
    ],
  },
]);

navigator.serviceWorker?.register("/sw.js").catch(() => {});

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <RouterProvider router={router} />
  </StrictMode>,
);
