package de.testo.packmixer;

import java.util.HashMap;
import java.util.Map;

/**
 * Colour ramps of a pack made from a few colours, the same way the 8 style packs were made (sramps.py): every
 * material (blade, metal, handle, glow ...) gets eight steps from dark to light, with the lightness and colour of
 * the steps that the 30 colour packs have in the middle, in the hue of the chosen colour. Pure maths in the OKLab
 * colour space, no Minecraft classes.
 */
final class ColorRamps {
	private ColorRamps() {
	}

	private static final String LETTERS = "AMCGDEHFIS";
	/** Lightness of the eight steps of every ramp (middle of the 30 colour packs). */
	private static final double[][] LM = {
			{0.1809, 0.2799, 0.4045, 0.5183, 0.6251, 0.7440, 0.8749, 0.9710},
			{0.1002, 0.1578, 0.2105, 0.2607, 0.3711, 0.5616, 0.7121, 0.8107},
			{0.2043, 0.3497, 0.4796, 0.6035, 0.7138, 0.8052, 0.8947, 0.9844},
			{0.1306, 0.1838, 0.2319, 0.2767, 0.3466, 0.4556, 0.5667, 0.6760},
			{0.0865, 0.1338, 0.1772, 0.2175, 0.2808, 0.3815, 0.4830, 0.5836},
			{0.3798, 0.5282, 0.6598, 0.7874, 0.8803, 0.9171, 0.9529, 0.9898},
			{0.3600, 0.4580, 0.5455, 0.6289, 0.7141, 0.8064, 0.8988, 0.9894},
			{0.4202, 0.5698, 0.7040, 0.8319, 0.9200, 0.9423, 0.9631, 0.9850},
			{0.2003, 0.3826, 0.5460, 0.7024, 0.8184, 0.8687, 0.9197, 0.9702},
			{0.2399, 0.3339, 0.4171, 0.4981, 0.5852, 0.6873, 0.7898, 0.8924}};
	/** Colour of the steps relative to the most colourful one. */
	private static final double[][] CM = {
			{0.4922, 0.7293, 0.8458, 0.9642, 1.0000, 0.8280, 0.5525, 0.2219},
			{0.3168, 0.4200, 0.4872, 0.5496, 0.6337, 0.6894, 0.8234, 1.0000},
			{0.6385, 0.7489, 0.8593, 0.9665, 1.0000, 0.8377, 0.6255, 0.3113},
			{0.6310, 0.7365, 0.8545, 0.9667, 1.0000, 0.8368, 0.6244, 0.3931},
			{0.6216, 0.7463, 0.8542, 0.9622, 1.0000, 0.8329, 0.6253, 0.3953},
			{0.6623, 0.7758, 0.8848, 1.0000, 0.9526, 0.6732, 0.3995, 0.1050},
			{0.6430, 0.7493, 0.8584, 0.9651, 1.0000, 0.7994, 0.4349, 0.0634},
			{0.6561, 0.7730, 0.8762, 1.0000, 0.9763, 0.7893, 0.5733, 0.2533},
			{0.6389, 0.7531, 0.8550, 0.9630, 1.0000, 0.8416, 0.6282, 0.3366},
			{0.6406, 0.7525, 0.8575, 0.9656, 1.0000, 0.8392, 0.6297, 0.3861}};
	/** How colourful every material is compared to the chosen colour. */
	private static final Map<Character, Double> K = Map.of('A', 1.0, 'H', 0.95, 'E', 1.05, 'F', 0.55, 'I', 0.32, 'M', 0.45, 'C', 0.45, 'G', 0.32, 'D', 0.28);

	/**
	 * Ramps of a pack. style "eis" light and pastel, "nacht" deep and saturated, "v" clear like the V packs. deep / main /
	 * light are the colours of its sky, eye the colour of the totem's eyes and the glow.
	 */
	static Map<Character, int[]> ramps(String style, int deep, int main, int light, int eye) {
		double[] d = oklab(deep), m = oklab(main), l = oklab(light), e = oklab(eye);
		Map<Character, int[]> out = new HashMap<>();
		for (int li = 0; li < LETTERS.length(); li++) {
			char x = LETTERS.charAt(li);
			double pk, h;
			if (x == 'S') { // earth: brown, a little towards the main colour
				h = hmix(Math.toRadians(62), m[2], 0.25);
				pk = 0.055;
			} else {
				double[] role = x == 'E' ? e : x == 'C' ? l : x == 'G' || x == 'D' ? d : m;
				h = role[2];
				pk = Math.min(0.32, role[1] * K.get(x));
				if (x == 'A' || x == 'H') pk = Math.max(pk, role[1] * 0.9);
			}
			double[] ls = LM[li].clone();
			if (style.equals("eis") && "AHFIMC".indexOf(x) >= 0) {
				for (int i = 0; i < 8; i++) ls[i] = ls[i] + (1 - ls[i]) * 0.30;
				pk *= 0.85;
			}
			if (style.equals("nacht") && "AHMD".indexOf(x) >= 0) {
				for (int i = 0; i < 8; i++) ls[i] *= 0.86;
				pk = Math.min(0.33, pk * 1.15);
			}
			int[] r = new int[8];
			for (int i = 0; i < 8; i++) r[i] = torgb(ls[i], pk * CM[li][i], h);
			out.put(x, r);
		}
		out.put('X', new int[]{eye & 0xFFFFFF});
		return out;
	}

	/** The three colours of the sky (deep, main, light) from the chosen colour, like the skies of the style packs. */
	static int[] skyColors(String style, int main, int accent) {
		double[] m = oklab(main), a = oklab(accent);
		double c = m[1], h = m[2];
		return switch (style) {
			case "eis" -> new int[]{torgb(0.33, Math.min(c, 0.08), h), torgb(0.79, Math.min(Math.max(c, 0.05), 0.10), h), torgb(0.965, 0.02, h)};
			case "nacht" -> new int[]{torgb(0.14, Math.min(c, 0.06), h), torgb(0.45, Math.max(0.12, Math.min(c, 0.20)), h), torgb(0.90, 0.03, h)};
			default -> new int[]{torgb(0.22, Math.min(c, 0.10), h), torgb(0.52, Math.min(0.22, Math.max(c, 0.12)), h),
					torgb(Math.max(0.72, a[0]), Math.min(0.16, Math.max(a[1], 0.08)), a[2])};
		};
	}

	/** A bright, strong version of a colour: totem eyes and glow when no second colour was chosen. */
	static int bright(int rgb) {
		double[] m = oklab(rgb);
		return torgb(Math.max(0.78, m[0]), Math.max(0.12, m[1]), m[2]);
	}

	// ------------------------------------------------------------------ OKLab

	private static double lin(int c) {
		double v = c / 255.0;
		return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
	}

	private static double unlin(double c) {
		c = Math.max(0, c);
		return c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
	}

	/** Lightness, colourfulness and hue (radians) of an RGB colour. */
	static double[] oklab(int rgb) {
		double r = lin((rgb >> 16) & 255), g = lin((rgb >> 8) & 255), b = lin(rgb & 255);
		double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
		double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
		double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
		double L = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
		double A = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
		double B = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
		return new double[]{L, Math.hypot(A, B), Math.atan2(B, A)};
	}

	private static double[] conv(double L, double C, double h) {
		double a = C * Math.cos(h), b = C * Math.sin(h);
		double l = L + 0.3963377774 * a + 0.2158037573 * b, m = L - 0.1055613458 * a - 0.0638541728 * b, s = L - 0.0894841775 * a - 1.2914855480 * b;
		l = l * l * l;
		m = m * m * m;
		s = s * s * s;
		return new double[]{4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s, -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
				-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s};
	}

	private static boolean outside(double[] c) {
		return Math.min(c[0], Math.min(c[1], c[2])) < -1e-4 || Math.max(c[0], Math.max(c[1], c[2])) > 1 + 1e-4;
	}

	/** RGB of a lightness / colourfulness / hue; too much colour for RGB is reduced until it fits. */
	static int torgb(double L, double C, double h) {
		double[] c = conv(L, C, h);
		if (outside(c)) {
			double lo = 0, hi = C;
			for (int i = 0; i < 24; i++) {
				double mid = (lo + hi) / 2;
				if (outside(conv(L, mid, h))) hi = mid;
				else lo = mid;
			}
			c = conv(L, lo, h);
		}
		int r = (int) Math.round(unlin(Math.min(1, c[0])) * 255), g = (int) Math.round(unlin(Math.min(1, c[1])) * 255), b = (int) Math.round(unlin(Math.min(1, c[2])) * 255);
		return (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
	}

	private static double hmix(double a, double b, double t) {
		return Math.atan2((1 - t) * Math.sin(a) + t * Math.sin(b), (1 - t) * Math.cos(a) + t * Math.cos(b));
	}
}
