// Pages that are reachable without a session.
export const AUTH_ROUTES = ['/login', '/register', '/forgot-password', '/reset-password', '/register-invite'];

export const isAuthRoute = (url: string): boolean => AUTH_ROUTES.some(r => url.startsWith(r));
