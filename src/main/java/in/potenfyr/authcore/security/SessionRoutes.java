package in.potenfyr.authcore.security;

import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import in.potenfyr.authcore.AuthCoreServer;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Retry only authlib's join check, with the original proof, IP and TLS verification. */
public final class SessionRoutes implements InvocationHandler {
  private final Object original;
  private final List<String> routes;
  private final Map<String, Object> clients = new HashMap<>();
  private final Object service;
  private static volatile SessionRoutes cached;

  private SessionRoutes(Object original, List<String> routes, Class<?> type) {
    this.original = original;
    this.routes = List.copyOf(routes);
    service = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, this);
  }

  public static Object wrap(Object original) {
    var config = AuthCoreServer.config;
    if (original == null || config == null || config.session == null) return original;
    var policy = config.session;
    var routes = policy.sessionRoutes();
    if (routes.size() < 2 || "profile".equals(routes.get(1)) || !policy.validLoginPolicy()) return original;
    var existing = cached;
    if (existing != null && (existing.service == original
        || (existing.original == original && existing.routes.equals(routes)))) return existing.service;
    // The interface changed from MinecraftSessionService to SessionService in newer authlib.
    if (java.lang.reflect.Proxy.isProxyClass(original.getClass())
        && java.lang.reflect.Proxy.getInvocationHandler(original) instanceof SessionRoutes) return original;
    for (Class<?> c = original.getClass(); c != null; c = c.getSuperclass()) {
      for (Class<?> type : c.getInterfaces()) {
        if (!type.getName().startsWith("com.mojang.authlib.minecraft.")
            || !type.getSimpleName().endsWith("SessionService")) continue;
        var wrapper = new SessionRoutes(original, routes, type);
        cached = wrapper;
        return wrapper.service;
      }
    }
    return original;
  }

  @Override
  public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
    try {
      return method.invoke(original, args);
    } catch (InvocationTargetException first) {
      if (!method.getName().equals("hasJoinedServer") || method.getParameterCount() != 3
          || !(first.getCause() instanceof AuthenticationUnavailableException)) throw first.getCause();
      for (int i = 1; i < routes.size(); i++) {
        String route = routes.get(i);
        if ("profile".equals(route)) break;
        String label = route.split(":", 2)[0];
        AuthCoreServer.LOGGER.login("Session unavailable | attempting fallback {} ({})", i, label);
        try {
          Object target = "retry".equals(route) ? original : client(route);
          Object result = method.invoke(target, args);
          AuthCoreServer.LOGGER.login("Session fallback {} | {}", label,
              result == null ? "session rejected, stopping" : "session response received");
          return result;
        } catch (InvocationTargetException error) {
          if (!(error.getCause() instanceof AuthenticationUnavailableException)) throw error.getCause();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
          AuthCoreServer.LOGGER.login("Session fallback {} unavailable ({})", label,
              unavailable.getClass().getSimpleName());
        }
      }
      throw first.getCause();
    }
  }

  private synchronized Object client(String route) throws ReflectiveOperationException {
    Object existing = clients.get(route);
    if (existing != null) return existing;
    URI uri = URI.create(route);
    Proxy proxy = new Proxy("http".equals(uri.getScheme()) ? Proxy.Type.HTTP : Proxy.Type.SOCKS,
        new InetSocketAddress(uri.getHost(), uri.getPort()));
    Object factory;
    try {
      Class<?> discovery = Class.forName("com.mojang.authlib.services.MinecraftServicesDiscoveryService");
      try {
        factory = discovery.getMethod("create", Proxy.class).invoke(null, proxy);
      } catch (NoSuchMethodException newer) {
        factory = discovery.getMethod("create", Proxy.class, String.class).invoke(null, proxy, "AuthCore");
      }
    } catch (ClassNotFoundException legacy) {
      factory = Class.forName("com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService")
          .getConstructor(Proxy.class).newInstance(proxy);
    }
    Object created = factory.getClass().getMethod("createMinecraftSessionService").invoke(factory);
    clients.put(route, created);
    return created;
  }
}
