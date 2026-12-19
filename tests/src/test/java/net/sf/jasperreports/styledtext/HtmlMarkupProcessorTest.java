/*
 * JasperReports - Free Java Reporting Library.
 * Copyright (C) 2001 - 2026 Actian Corporation, a division of HCL Software. All rights reserved.
 * https://www.jaspersoft.com
 *
 * Unless you have purchased a commercial license agreement from Actian,
 * the following license terms apply:
 *
 * This program is part of JasperReports.
 *
 * JasperReports is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * JasperReports is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with JasperReports. If not, see <https://www.gnu.org/licenses/>.
 */
package net.sf.jasperreports.styledtext;

import org.testng.annotations.Test;

import net.sf.jasperreports.engine.util.HtmlEditorKitMarkupProcessor;

/**
 *
 */
public class HtmlMarkupProcessorTest {

	private String convert(String html) {
		return new HtmlEditorKitMarkupProcessor().convert(html);
	}

	@Test
	public void preLineBreaks() {
		assert "A\nB".equals(convert("<pre>A\nB</pre>"));
		assert "A\nB\nC".equals(convert("<pre>A\nB\nC</pre>"));
	}

	@Test
	public void preBlankLines() {
		assert "A\n\nB".equals(convert("<pre>A\n\nB</pre>"));
		assert "A\n\n\nB".equals(convert("<pre>A\n\n\nB</pre>"));
	}

	@Test
	public void preInlineMarkupLineBreak() {
		assert "Ax\nB".equals(convert("<pre>A<b>x</b>\nB</pre>"));
	}

	@Test
	public void blockLineBreaks() {
		assert "A\nB".equals(convert("<p>A</p><p>B</p>"));
		assert "A\nB".equals(convert("<div>A</div><div>B</div>"));
		assert "A\nB".equals(convert("<pre>A</pre><pre>B</pre>"));
		assert "A\n\nB".equals(convert("<p>A</p><p></p><p>B</p>"));
		assert "A\nB".equals(convert("A<br>B"));
		assert "A\n\nB".equals(convert("A<br><br>B"));
	}
}
