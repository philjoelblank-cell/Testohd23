package de.testo.styles;

import org.slf4j.Logger;
import org.slf4j.Marker;
import org.slf4j.event.Level;
import org.slf4j.helpers.AbstractLogger;
import org.slf4j.helpers.MessageFormatter;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * The mod's log: like the normal one, but nothing personal goes into it – your home folder becomes "~",
 * your computer's user name becomes "user" and the GitHub name of the update source is left out.
 */
final class SafeLogger extends AbstractLogger {
	private final transient Logger out;
	private static final String HOME = System.getProperty("user.home", ""), USER = System.getProperty("user.name", "");

	SafeLogger(Logger out) {
		this.out = out;
		this.name = out.getName();
	}

	static String clean(String s) {
		if (s == null) return null;
		if (HOME.length() > 2) {
			s = s.replace(HOME, "~");
			s = s.replace(HOME.replace('\\', '/'), "~");
		}
		if (USER.length() > 1) s = s.replaceAll("(?i)(?<![A-Za-z0-9])" + java.util.regex.Pattern.quote(USER) + "(?![A-Za-z0-9])", "user");
		return s.replace(Updater.owner(), "<repo>");
	}

	@Override
	protected void handleNormalizedLoggingCall(Level level, Marker marker, String msg, Object[] args, Throwable t) {
		String text = clean(MessageFormatter.basicArrayFormat(msg, args));
		if (t != null) {
			StringWriter sw = new StringWriter();
			t.printStackTrace(new PrintWriter(sw));
			text += System.lineSeparator() + clean(sw.toString());
		}
		switch (level) {
			case ERROR -> out.error(text);
			case WARN -> out.warn(text);
			case INFO -> out.info(text);
			case DEBUG -> out.debug(text);
			default -> out.trace(text);
		}
	}

	@Override
	protected String getFullyQualifiedCallerName() {
		return null;
	}

	@Override public boolean isTraceEnabled() { return out.isTraceEnabled(); }
	@Override public boolean isTraceEnabled(Marker m) { return out.isTraceEnabled(); }
	@Override public boolean isDebugEnabled() { return out.isDebugEnabled(); }
	@Override public boolean isDebugEnabled(Marker m) { return out.isDebugEnabled(); }
	@Override public boolean isInfoEnabled() { return out.isInfoEnabled(); }
	@Override public boolean isInfoEnabled(Marker m) { return out.isInfoEnabled(); }
	@Override public boolean isWarnEnabled() { return out.isWarnEnabled(); }
	@Override public boolean isWarnEnabled(Marker m) { return out.isWarnEnabled(); }
	@Override public boolean isErrorEnabled() { return out.isErrorEnabled(); }
	@Override public boolean isErrorEnabled(Marker m) { return out.isErrorEnabled(); }
}
