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
package net.sf.jasperreports.charts.fill;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.awt.geom.Rectangle2D;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintImage;
import net.sf.jasperreports.engine.JRPrintImageAreaHyperlink;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.xml.JRXmlLoader;
import net.sf.jasperreports.renderers.AreaHyperlinksRenderable;
import net.sf.jasperreports.renderers.Renderable;

/**
 * Checks that Gantt chart item hyperlinks end up as image area hyperlinks.
 * <p>
 * JFreeChart creates one chart entity per subtask bar, but it only identifies it by
 * series and task, so each task gets the hyperlink of its first subtask that has one.
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public class GanttHyperlinksTest
{
	private static final String REPORT = "net/sf/jasperreports/charts/fill/GanttHyperlinksReport.jrxml";
	private static final String LINK_PREFIX = "http://localhost/";

	private JasperPrint jasperPrint;

	@BeforeClass
	public void fillReport() throws Exception
	{
		JasperReport report;
		try (InputStream is = getClass().getClassLoader().getResourceAsStream(REPORT))
		{
			assertNotNull(is, "test report not found: " + REPORT);
			report = JasperCompileManager.compileReport(JRXmlLoader.load(is));
		}

		List<Map<String, ?>> rows = new ArrayList<>();
		// S1/T1 has two subtasks: the first one ("a") provides the task link
		rows.add(row("S1", "T1", "a", 1, 3));
		rows.add(row("S1", "T1", "b", 4, 6));
		rows.add(row("S1", "T2", "c", 2, 5));
		// same task name in another series gets its own link
		rows.add(row("S2", "T1", "d", 1, 4));

		jasperPrint = JasperFillManager.fillReport(report, new HashMap<>(), new JRMapCollectionDataSource(rows));
	}

	@Test
	public void ganttItemHyperlinksAreRendered() throws Exception
	{
		List<JRPrintImageAreaHyperlink> areaHyperlinks = getAreaHyperlinks("ganttLinks");

		assertNotNull(areaHyperlinks, "no area hyperlinks");
		// one area per subtask bar
		assertEquals(areaHyperlinks.size(), 4, "area hyperlinks");

		Set<String> references = new HashSet<>();
		for (JRPrintImageAreaHyperlink areaHyperlink : areaHyperlinks)
		{
			assertNotNull(areaHyperlink.getHyperlink(), "area without hyperlink");
			references.add(areaHyperlink.getHyperlink().getHyperlinkReference());
		}

		Set<String> expected = new HashSet<>(Arrays.asList(
			LINK_PREFIX + "S1/T1/a",
			LINK_PREFIX + "S1/T2/c",
			LINK_PREFIX + "S2/T1/d"
			));
		assertEquals(references, expected, "hyperlink references");
	}

	@Test
	public void ganttWithoutItemHyperlinksHasNoAreas() throws Exception
	{
		Renderable renderer = getChartImage("ganttNoLinks").getRenderer();
		assertTrue(renderer instanceof AreaHyperlinksRenderable, "unexpected renderer " + renderer);
		assertFalse(((AreaHyperlinksRenderable) renderer).hasImageAreaHyperlinks(), "chart without links has image area hyperlinks");
	}

	@Test
	public void ganttWithEmptyItemHyperlinksHasNoAreas() throws Exception
	{
		// an item hyperlink of type None without a tooltip is empty and must not create areas
		Renderable renderer = getChartImage("ganttEmptyLinks").getRenderer();
		assertTrue(renderer instanceof AreaHyperlinksRenderable, "unexpected renderer " + renderer);
		assertFalse(((AreaHyperlinksRenderable) renderer).hasImageAreaHyperlinks(), "chart with empty links has image area hyperlinks");
	}

	@Test
	public void ganttTooltipOnlyItemHyperlinksAreRendered() throws Exception
	{
		// an item hyperlink of type None with a tooltip is not empty: the tooltips must be kept
		List<JRPrintImageAreaHyperlink> areaHyperlinks = getAreaHyperlinks("ganttTooltips");

		assertNotNull(areaHyperlinks, "no area hyperlinks");
		assertEquals(areaHyperlinks.size(), 4, "area hyperlinks");

		Set<String> tooltips = new HashSet<>();
		for (JRPrintImageAreaHyperlink areaHyperlink : areaHyperlinks)
		{
			assertNotNull(areaHyperlink.getHyperlink(), "area without hyperlink");
			tooltips.add(areaHyperlink.getHyperlink().getHyperlinkTooltip());
		}
		assertEquals(tooltips, new HashSet<>(Arrays.asList("S1/T1/a", "S1/T2/c", "S2/T1/d")), "tooltips");
	}

	private List<JRPrintImageAreaHyperlink> getAreaHyperlinks(String key) throws Exception
	{
		JRPrintImage image = getChartImage(key);
		Renderable renderer = image.getRenderer();
		assertTrue(renderer instanceof AreaHyperlinksRenderable, "unexpected renderer " + renderer);
		AreaHyperlinksRenderable areaRenderer = (AreaHyperlinksRenderable) renderer;
		assertTrue(areaRenderer.hasImageAreaHyperlinks(), key + ": renderer has no image area hyperlinks");
		return areaRenderer.getImageAreaHyperlinks(new Rectangle2D.Double(0, 0, image.getWidth(), image.getHeight()));
	}

	private JRPrintImage getChartImage(String key)
	{
		assertEquals(jasperPrint.getPages().size(), 1, "pages");
		for (JRPrintElement element : jasperPrint.getPages().get(0).getElements())
		{
			if (element instanceof JRPrintImage && key.equals(element.getKey()))
			{
				return (JRPrintImage) element;
			}
		}
		throw new AssertionError("chart image not found: " + key);
	}

	private static Map<String, ?> row(String series, String task, String subtask, int startDay, int endDay)
	{
		Map<String, Object> row = new HashMap<>();
		row.put("series", series);
		row.put("task", task);
		row.put("subtask", subtask);
		row.put("start", date(startDay));
		row.put("end", date(endDay));
		return row;
	}

	private static java.util.Date date(int day)
	{
		Calendar calendar = Calendar.getInstance();
		calendar.clear();
		calendar.set(2026, Calendar.JANUARY, day);
		return calendar.getTime();
	}
}
