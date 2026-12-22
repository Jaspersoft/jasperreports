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
 * along with JasperReports. If not, see <http://www.gnu.org/licenses/>.
 */
package net.sf.jasperreports.engine.export.ooxml;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Dimension2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.testng.Assert;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRBaseLineBox;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;
import net.sf.jasperreports.engine.type.ScaleImageEnum;
import net.sf.jasperreports.engine.util.SimpleDimension2D;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;

/**
 * Tests the bottom cell margins written for a row of elements of the same height, in one table row.
 * <p>
 * Word draws a row of exact height that height plus the largest bottom margin plus bottom border in the row,
 * less the row's thickest bottom border, and LibreOffice that height plus the largest bottom margin, so they
 * differ when no cell has both the largest bottom padding and the thickest bottom border. The cells of images
 * with the thickest bottom border are then written with the row's largest bottom padding, which makes them
 * agree; other cells keep their own, as a larger bottom margin could cut off their content.
 * <p>
 * Each element is 120 x 80 with a 0.5 border, except the bottom border, and the same padding on all sides.
 * The cell margins are read back from word/document.xml in twips, 20 a point at the default 72 dpi.
 */
public class DocxCellBottomMarginTest
{
	private static final int WIDTH = 120;
	private static final int HEIGHT = 80;
	private static final int GAP = 10;

	private static final Pattern BOTTOM_MARGIN = Pattern.compile("<w:tcMar>.*?<w:bottom w:w=\"(\\d+)\"", Pattern.DOTALL);
	private static final Pattern ROW_HEIGHT = Pattern.compile("<w:trHeight w:hRule=\"\\w+\" w:val=\"(\\d+)\"");

	private static class BlackRenderer extends AbstractRenderToImageAwareRenderer implements Graphics2DRenderable, DimensionRenderable
	{
		private static final long serialVersionUID = 1L;

		@Override
		public Dimension2D getDimension(JasperReportsContext jasperReportsContext)
		{
			return new SimpleDimension2D(50.6, 30.3);
		}

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			grx.setColor(Color.BLACK);
			grx.fill(rectangle);
		}
	}

	/**
	 * No image has both the largest bottom padding (10) and the thickest bottom border (6): the images with
	 * the thickest bottom border get the largest bottom padding.
	 */
	@Test
	public void imagesWithThickestBorderGetLargestPadding() throws JRException, IOException
	{
		checkBottomMargins(
			new Object[][]{{"image", 4, 0.5f}, {"image", 10, 0.5f}, {"image", 2, 6f}, {"image", 0, 6f}},
			4, 10, 10, 10
			);
	}

	/**
	 * An image has both the largest bottom padding and the thickest bottom border: every cell keeps its own.
	 */
	@Test
	public void cellWithBothMaximaKeepsPaddings() throws JRException, IOException
	{
		checkBottomMargins(
			new Object[][]{{"image", 4, 0.5f}, {"image", 10, 6f}, {"image", 2, 6f}},
			4, 10, 2
			);
	}

	/**
	 * Only a text element has the thickest bottom border: it keeps its own bottom padding, as a larger one
	 * could cut off its text, and so do the images.
	 */
	@Test
	public void textKeepsPadding() throws JRException, IOException
	{
		checkBottomMargins(
			new Object[][]{{"image", 10, 0.5f}, {"text", 2, 6f}, {"image", 4, 0.5f}},
			10, 2, 4
			);
	}

	/**
	 * All bottom borders alike: every cell keeps its own bottom padding.
	 */
	@Test
	public void sameBordersKeepPaddings() throws JRException, IOException
	{
		checkBottomMargins(
			new Object[][]{{"image", 4, 0.5f}, {"image", 10, 0.5f}, {"text", 2, 0.5f}},
			4, 10, 2
			);
	}

	/**
	 * @param cells per element: "image" or "text", the padding, and the bottom border width
	 * @param expectedBottomMargins the bottom margin written for each element, in points
	 */
	private void checkBottomMargins(Object[][] cells, int... expectedBottomMargins) throws JRException, IOException
	{
		JasperPrint print = new JasperPrint();
		print.setName("DocxCellBottomMargin");
		print.setPageWidth(cells.length * (WIDTH + GAP));
		print.setPageHeight(HEIGHT + GAP);

		JRBasePrintPage page = new JRBasePrintPage();
		int maxBottomPadding = 0;
		for (int c = 0; c < cells.length; c++)
		{
			int padding = (Integer)cells[c][1];
			float bottomBorder = (Float)cells[c][2];
			maxBottomPadding = Math.max(maxBottomPadding, padding);

			JRPrintElement element;
			JRBaseLineBox box;
			if ("image".equals(cells[c][0]))
			{
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setScaleImage(ScaleImageEnum.CLIP);
				image.setRenderer(new BlackRenderer());
				box = (JRBaseLineBox)image.getLineBox();
				element = image;
			}
			else
			{
				JRBasePrintText text = new JRBasePrintText(print.getDefaultStyleProvider());
				text.setText("text");
				box = (JRBaseLineBox)text.getLineBox();
				element = text;
			}
			box.setPadding(padding);
			box.getPen().setLineWidth(0.5f);
			box.getBottomPen().setLineWidth(bottomBorder);
			element.setX(c * (WIDTH + GAP));
			element.setY(0);
			element.setWidth(WIDTH);
			element.setHeight(HEIGHT);
			page.addElement(element);
		}
		print.addPage(page);

		String document = exportDocument(print);

		List<Integer> bottomMargins = new ArrayList<>();
		Matcher matcher = BOTTOM_MARGIN.matcher(document);
		while (matcher.find())
		{
			bottomMargins.add(Integer.parseInt(matcher.group(1)));
		}
		List<Integer> expected = new ArrayList<>();
		for (int margin : expectedBottomMargins)
		{
			expected.add(margin * 20);
		}
		Assert.assertEquals(bottomMargins, expected, "bottom margins, in twips, of " + Arrays.deepToString(cells));

		// the row height is unchanged: the element height less the largest bottom padding
		Matcher rowHeight = ROW_HEIGHT.matcher(document);
		Assert.assertTrue(rowHeight.find(), "row height");
		Assert.assertEquals(Integer.parseInt(rowHeight.group(1)), (HEIGHT - maxBottomPadding) * 20, "row height, in twips");
	}

	private static String exportDocument(JasperPrint print) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JRDocxExporter exporter = new JRDocxExporter(new SimpleJasperReportsContext());
		exporter.setExporterInput(new SimpleExporterInput(print));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();

		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray())))
		{
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null)
			{
				if ("word/document.xml".equals(entry.getName()))
				{
					ByteArrayOutputStream document = new ByteArrayOutputStream();
					byte[] buffer = new byte[8192];
					int read;
					while ((read = zip.read(buffer)) > 0)
					{
						document.write(buffer, 0, read);
					}
					return new String(document.toByteArray(), StandardCharsets.UTF_8);
				}
			}
		}
		Assert.fail("word/document.xml not found");
		return null;
	}
}
