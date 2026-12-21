package io.github.debajdutta.gateway.edge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;

/**
 * A stand-in for order-service: a JDK HTTP server on a free local port that answers {@code 200 {"ok":true}} (after
 * an optional delay) and records the last request it received, so tests can check what the gateway forwarded.
 */
public final class StubOrderService {

	/** What the stub received. Header names are as the JDK server normalises them (first letter upper case). */
	public record Received(String method, String path, String query, Map<String, List<String>> headers) {

		public String header(String name) {
			List<String> values = headers.get(name);
			return values == null || values.isEmpty() ? null : values.get(0);
		}
	}

	private final HttpServer server;
	private final AtomicReference<Received> last = new AtomicReference<>();
	private final AtomicInteger calls = new AtomicInteger();

	private StubOrderService(Duration delay) {
		try {
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		server.createContext("/", exchange -> {
			calls.incrementAndGet();
			Headers headers = exchange.getRequestHeaders();
			last.set(new Received(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
					exchange.getRequestURI().getRawQuery(), Map.copyOf(headers)));
			sleep(delay);
			byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
	}

	public static StubOrderService start() {
		return new StubOrderService(Duration.ZERO);
	}

	static StubOrderService startSlow(Duration delay) {
		return new StubOrderService(delay);
	}

	public String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	public Received last() {
		return last.get();
	}

	public int calls() {
		return calls.get();
	}

	/** A local port nothing listens on: order-service "down". */
	static String unusedUrl() {
		try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			return "http://127.0.0.1:" + socket.getLocalPort();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static void sleep(Duration delay) {
		if (!delay.isZero()) {
			try {
				Thread.sleep(delay);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		}
	}
}
