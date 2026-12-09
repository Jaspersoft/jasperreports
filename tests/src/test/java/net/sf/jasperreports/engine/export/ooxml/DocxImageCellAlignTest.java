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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.testng.Assert;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;
import net.sf.jasperreports.engine.type.HorizontalImageAlignEnum;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.type.ScaleImageEnum;
import net.sf.jasperreports.engine.type.VerticalImageAlignEnum;
import net.sf.jasperreports.engine.type.VerticalTextAlignEnum;
import net.sf.jasperreports.engine.util.SimpleDimension2D;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;

/**
 * Tests that the table cell of an image in a DOCX is aligned to the top, whatever the image's
 * vertical alignment.
 * <p>
 * The image is anchored relative to its paragraph, and its alignment offsets are already in the
 * anchor position. A cell aligned to the middle or bottom would move the paragraph down, and
 * the image with it, applying the alignment a second time; LibreOffice does that.
 * Text cells must keep their own vertical alignment.
 */
public class DocxImageCellAlignTest
{
	private static final int BOX_WIDTH = 120;
	private static final int BOX_HEIGHT = 80;
	private static final int PADDING = 4;
	private static final int GAP = 10;

	private static final ScaleImageEnum[] SCALE_IMAGES = {ScaleImageEnum.CLIP, ScaleImageEnum.RETAIN_SHAPE, ScaleImageEnum.FILL_FRAME};
	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};
	private static final VerticalTextAlignEnum[] TEXT_V_ALIGNS = {VerticalTextAlignEnum.TOP, VerticalTextAlignEnum.MIDDLE, VerticalTextAlignEnum.BOTTOM};
	private static final String[] TEXT_V_ALIGN_VALUES = {"top", "center", "bottom"};

	private static final Pattern CELL = Pattern.compile("<w:tc>(.*?)</w:tc>", Pattern.DOTALL);
	private static final Pattern V_ALIGN = Pattern.compile("<w:vAlign w:val=\"(\\w+)\"");
	private static final Pattern TEXT_MARKER = Pattern.compile(">text-(\\d+)<");

	/**
	 * Black rectangle with a fractional natural size, smaller than the box.
	 */
	private static class FractionalSizeRenderer extends AbstractRenderToImageAwareRenderer implements Graphics2DRenderable, DimensionRenderable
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

	@Test
	public void imageCellsAlignedToTop() throws JRException, IOException
	{
		int columns = H_ALIGNS.length * V_ALIGNS.length;
		int rows = SCALE_IMAGES.length * ROTATIONS.length;

		JasperPrint print = new JasperPrint();
		print.setName("DocxImageCellAlign");
		print.setPageWidth(columns * (BOX_WIDTH + GAP));
		print.setPageHeight((rows + 1) * (BOX_HEIGHT + GAP));

		JRBasePrintPage page = new JRBasePrintPage();
		FractionalSizeRenderer renderer = new FractionalSizeRenderer();
		for (int r = 0; r < rows; r++)
		{
			for (int c = 0; c < columns; c++)
			{
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setX(c * (BOX_WIDTH + GAP));
				image.setY(r * (BOX_HEIGHT + GAP));
				image.setWidth(BOX_WIDTH);
				image.setHeight(BOX_HEIGHT);
				image.getLineBox().setPadding(PADDING);
				image.setScaleImage(SCALE_IMAGES[r / ROTATIONS.length]);
				image.setRotation(ROTATIONS[r % ROTATIONS.length]);
				image.setHorizontalImageAlign(H_ALIGNS[c / V_ALIGNS.length]);
				image.setVerticalImageAlign(V_ALIGNS[c % V_ALIGNS.length]);
				image.setRenderer(renderer);
				page.addElement(image);
			}
		}
		// a row of text elements below the images, one per vertical alignment
		for (int t = 0; t < TEXT_V_ALIGNS.length; t++)
		{
			JRBasePrintText text = new JRBasePrintText(print.getDefaultStyleProvider());
			text.setX(t * (BOX_WIDTH + GAP));
			text.setY(rows * (BOX_HEIGHT + GAP));
			text.setWidth(BOX_WIDTH);
			text.setHeight(BOX_HEIGHT);
			text.setText("text-" + t);
			text.setVerticalTextAlign(TEXT_V_ALIGNS[t]);
			page.addElement(text);
		}
		print.addPage(page);

		String document = exportDocument(print);

		int imageCells = 0;
		int textCells = 0;
		List<String> errors = new ArrayList<>();
		Matcher cell = CELL.matcher(document);
		while (cell.find())
		{
			String content = cell.group(1);
			Matcher vAlign = V_ALIGN.matcher(content);
			String vAlignValue = vAlign.find() ? vAlign.group(1) : null;
			if (content.contains("<w:drawing>"))
			{
				if (!"top".equals(vAlignValue))
				{
					errors.add("image cell " + imageCells + ": vAlign " + vAlignValue + ", expected top");
				}
				imageCells++;
			}
			else
			{
				Matcher marker = TEXT_MARKER.matcher(content);
				if (marker.find())
				{
					int t = Integer.parseInt(marker.group(1));
					if (!TEXT_V_ALIGN_VALUES[t].equals(vAlignValue))
					{
						errors.add("text cell " + t + ": vAlign " + vAlignValue + ", expected " + TEXT_V_ALIGN_VALUES[t]);
					}
					textCells++;
				}
			}
		}

		Assert.assertEquals(imageCells, rows * columns, "image cells");
		Assert.assertEquals(textCells, TEXT_V_ALIGNS.length, "text cells");
		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong cells:\n" + String.join("\n", errors));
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
