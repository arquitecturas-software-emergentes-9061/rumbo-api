package com.uitopic.rumbo.subscriptions.infrastructure.payments;

import java.net.URI;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Checks the pages Stripe sends the payer back to before any checkout is created. Both URLs come only from
 * configuration, never from the request. A URL that cannot work is always a startup error. A URL on the payer's own
 * machine (localhost) is fine while developing, so it is only logged, unless the deployment asks for public URLs: then
 * it stops the start, because Stripe would send every payer of the deployed site to a page that does not exist.
 */
public final class CheckoutReturnUrls {
  static final String ORDER_ID = "{ORDER_ID}";
  private static final Logger LOG = LoggerFactory.getLogger(CheckoutReturnUrls.class);
  private static final String SAMPLE_ORDER = "00000000-0000-4000-8000-000000000000";

  private CheckoutReturnUrls() { }

  /**
   * @param property     name of the property, for the message
   * @param variable     environment variable that sets it, for the message
   * @param url          configured URL, with the {@code {ORDER_ID}} placeholder
   * @param publicOnly   true where a local URL must stop the start (the deployed demo)
   * @throws IllegalStateException when the URL cannot be used, or is local and {@code publicOnly} is set
   */
  public static void check(String property, String variable, String url, boolean publicOnly) {
    if (url == null || url.isBlank()) throw invalid(property, variable, url, "is empty");
    if (!url.contains(ORDER_ID)) throw invalid(property, variable, url, "lacks the " + ORDER_ID + " placeholder");
    URI uri;
    try {
      uri = URI.create(url.strip().replace(ORDER_ID, SAMPLE_ORDER));
    } catch (IllegalArgumentException malformed) {
      throw invalid(property, variable, url, "is not a valid URL");
    }
    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
    if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null) {
      throw invalid(property, variable, url, "is not an absolute http or https URL");
    }
    if (!isLocal(uri.getHost())) return;
    if (publicOnly) {
      throw invalid(property, variable, url, "points to this machine; set " + variable
          + " to the deployed web app, or Stripe sends every payer to a page that does not exist");
    }
    LOG.warn("{} ({}) points to this machine: {}. That only works while the web app runs locally.",
        property, variable, url);
  }

  static boolean isLocal(String host) {
    String name = host.toLowerCase(Locale.ROOT);
    if (name.startsWith("[") && name.endsWith("]")) name = name.substring(1, name.length() - 1);
    if (name.endsWith(".")) name = name.substring(0, name.length() - 1);
    return name.equals("localhost") || name.endsWith(".localhost") || name.equals("0.0.0.0")
        || name.matches("127(\\.\\d{1,3}){3}") || name.equals("::1") || name.equals("0:0:0:0:0:0:0:1")
        || name.equals("::") || name.equals("0:0:0:0:0:0:0:0");
  }

  private static IllegalStateException invalid(String property, String variable, String url, String problem) {
    return new IllegalStateException(property + " (" + variable + ") " + problem + ": " + url);
  }
}
