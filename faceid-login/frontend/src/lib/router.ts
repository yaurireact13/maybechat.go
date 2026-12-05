import { useEffect, useState } from "react";

export type Route = "login" | "face" | "enroll" | "dashboard" | "station" | "remote" | "setup";
const ROUTES: Route[] = ["login", "face", "enroll", "dashboard", "station", "remote", "setup"];

function parse(): Route {
  const r = window.location.hash.replace(/^#\/?/, "").split("?")[0] as Route;
  return ROUTES.includes(r) ? r : "login";
}

export function navigate(route: Route) {
  window.location.hash = `#/${route === "login" ? "" : route}`;
}

export function useRoute(): Route {
  const [route, setRoute] = useState<Route>(parse);
  useEffect(() => {
    const on = () => setRoute(parse());
    window.addEventListener("hashchange", on);
    return () => window.removeEventListener("hashchange", on);
  }, []);
  return route;
}
