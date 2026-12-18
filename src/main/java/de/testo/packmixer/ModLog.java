package de.testo.packmixer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Keep local home directories and raw exception messages out of mod diagnostics. */
public final class ModLog {
    private static final Logger LOG = LoggerFactory.getLogger("Testo Styles");
    private static final Pattern HOME = Pattern.compile("(?i)(?:[A-Z]:)?[/\\\\](?:users|home)[/\\\\][^/\\\\\\r\\n]+");
    private static Object[] clean(Object[] args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object value = args[i];
            if (value instanceof Throwable error) value = error.getClass().getSimpleName();
            else if (value instanceof Path || value instanceof java.io.File) value = "<path>";
            if (value instanceof CharSequence text) value = HOME.matcher(text).replaceAll("<home>");
            out[i] = value;
        }
        return out;
    }
    public void debug(String msg, Object... args) { if (LOG.isDebugEnabled()) LOG.debug(msg, clean(args)); }
    public void info(String msg, Object... args) { LOG.info(msg, clean(args)); }
    public void warn(String msg, Object... args) { LOG.warn(msg, clean(args)); }
    public void error(String msg, Object... args) { LOG.error(msg, clean(args)); }
}
