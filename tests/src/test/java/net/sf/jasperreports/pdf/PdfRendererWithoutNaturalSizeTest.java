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
package net.sf.jasperreports.pdf;

import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.type.ScaleImageEnum;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.renderers.Graphics2DRenderable;
import net.sf.jasperreports.renderers.Renderable;

/**
 * Tests that the PDF exporter shows a renderer without a natural size, such as a draw-type chart,
 * at the image's available area whatever the report DPI, while the renderer still draws in report pixels.
 * For a quarter turn the renderer draws at the swapped area, so that the turned drawing fills the box
 * in every scale mode.
 * <p>
 * Every configuration is the same physical page: a 120 x 78 pt image with 3 pt padding at 9, 9 pt,
 * so 114 x 72 pt is available to the renderer at 12, 12 pt. The report geometry is that in report pixels.
 */
public class PdfRendererWithoutNaturalSizeTest
{
	private static final double PAGE_WIDTH = 240;
	private static final double PAGE_HEIGHT = 156;
	private static final double IMAGE_POSITION = 9;
	private static final double IMAGE_WIDTH = 120;
	private static final double IMAGE_HEIGHT = 78;
	private static final double PADDING = 3;
	private static final double AVAILABLE_WIDTH = IMAGE_WIDTH - 2 * PADDING;
	private static final double AVAILABLE_HEIGHT = IMAGE_HEIGHT - 2 * PADDING;

	// in points; well under any rounding to whole pixels or points, well over float noise
	private static final double TOLERANCE = 0.01;

	// the one image on the page: q a b c d e f cm /Name Do Q
	private static final Pattern IMAGE_PLACEMENT = Pattern.compile(
		"q ([-\\d.]+) ([-\\d.]+) ([-\\d.]+) ([-\\d.]+) ([-\\d.]+) ([-\\d.]+) cm /(\\w+) Do Q");

	/**
	 * Records the rectangle it is asked to draw into, with the transform in force, and fills it.
	 */
	private static class RecordingRenderer implements Renderable, Graphics2DRenderable
	{
		private static final long serialVersionUID = 1L;

		private final List<Rectangle2D> rectangles = new ArrayList<>();
		private final List<AffineTransform> transforms = new ArrayList<>();

		@Override
		public String getId()
		{
			return "recording";
		}

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			rectangles.add((Rectangle2D)rectangle.clone());
			transforms.add(grx.getTransform());
			grx.fill(rectangle);
		}
	}

	@DataProvider
	public Object[][] configurations()
	{
		List<Object[]> configurations = new ArrayList<>();
		for (int reportDpi : new int[]{72, 96, 144})
		{
			for (ScaleImageEnum scaleImage : new ScaleImageEnum[]{ScaleImageEnum.CLIP, ScaleImageEnum.RETAIN_SHAPE, ScaleImageEnum.FILL_FRAME})
			{
				for (RotationEnum rotation : RotationEnum.values())
				{
					configurations.add(new Object[]{reportDpi, scaleImage, rotation});
				}
			}
		}
		return configurations.toArray(new Object[configurations.size()][]);
	}

	@Test(dataProvider = "configurations")
	public void drawnAtAvailableArea(int reportDpi, ScaleImageEnum scaleImage, RotationEnum rotation) throws Exception
	{
		double pixelsPerPoint = reportDpi / 72d;
		boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;

		RecordingRenderer renderer = new RecordingRenderer();
		byte[] pdf = export(renderer, reportDpi, scaleImage, rotation);

		List<String> errors = new ArrayList<>();

		// the renderer draws in report pixels, as for every other Graphics2D consumer, at the area turned with the image
		Assert.assertEquals(renderer.rectangles.size(), 1, "render calls");
		Rectangle2D rectangle = renderer.rectangles.get(0);
		check(errors, "rendered width in report pixels", rectangle.getWidth(), (swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH) * pixelsPerPoint);
		check(errors, "rendered height in report pixels", rectangle.getHeight(), (swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT) * pixelsPerPoint);

		PdfReader reader = new PdfReader(pdf);
		try
		{
			String content = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
			Matcher placement = IMAGE_PLACEMENT.matcher(content);
			Assert.assertTrue(placement.find(), "no image placement in the page content:\n" + content);
			AffineTransform matrix = new AffineTransform(
				Double.parseDouble(placement.group(1)), Double.parseDouble(placement.group(2)),
				Double.parseDouble(placement.group(3)), Double.parseDouble(placement.group(4)),
				Double.parseDouble(placement.group(5)), Double.parseDouble(placement.group(6))
				);
			String xobjectName = placement.group(7);
			Assert.assertFalse(placement.find(), "more than one image placement in the page content:\n" + content);

			PdfDictionary xobjects = reader.getPageN(1).getAsDict(PdfName.RESOURCES).getAsDict(PdfName.XOBJECT);
			PdfDictionary xobject = (PdfDictionary)PdfReader.getPdfObject(xobjects.get(new PdfName(xobjectName)));
			PdfArray bbox = xobject.getAsArray(PdfName.BBOX);
			Assert.assertEquals(bbox.getAsNumber(0).doubleValue(), 0d, "bounding box left");
			Assert.assertEquals(bbox.getAsNumber(1).doubleValue(), 0d, "bounding box bottom");
			double templateWidth = bbox.getAsNumber(2).doubleValue();
			double templateHeight = bbox.getAsNumber(3).doubleValue();

			// the image covers the available area on the page, in points from the page's top-left corner
			Rectangle2D shown = matrix.createTransformedShape(new Rectangle2D.Double(0, 0, templateWidth, templateHeight)).getBounds2D();
			check(errors, "shown left", shown.getMinX(), IMAGE_POSITION + PADDING);
			check(errors, "shown top", PAGE_HEIGHT - shown.getMaxY(), IMAGE_POSITION + PADDING);
			check(errors, "shown width", shown.getWidth(), AVAILABLE_WIDTH);
			check(errors, "shown height", shown.getHeight(), AVAILABLE_HEIGHT);

			// the drawing's top-left corner, the template's top-left in PDF's upward y, lands where the rotation puts it:
			// at the box's bottom-left for Left, top-right for Right and bottom-right for UpsideDown
			Point2D corner = matrix.transform(new Point2D.Double(0, templateHeight), null);
			boolean right = rotation == RotationEnum.RIGHT || rotation == RotationEnum.UPSIDE_DOWN;
			boolean bottom = rotation == RotationEnum.LEFT || rotation == RotationEnum.UPSIDE_DOWN;
			check(errors, "drawing's top-left corner x", corner.getX(), IMAGE_POSITION + PADDING + (right ? AVAILABLE_WIDTH : 0));
			check(errors, "drawing's top-left corner y", PAGE_HEIGHT - corner.getY(), IMAGE_POSITION + PADDING + (bottom ? AVAILABLE_HEIGHT : 0));

			// and the renderer's rectangle covers the drawn template exactly, so the drawing is neither cut nor short
			Rectangle2D drawn = renderer.transforms.get(0).createTransformedShape(rectangle).getBounds2D();
			check(errors, "drawn left in the template", drawn.getMinX(), 0);
			check(errors, "drawn top in the template", drawn.getMinY(), 0);
			check(errors, "drawn width in the template", drawn.getWidth(), templateWidth);
			check(errors, "drawn height in the template", drawn.getHeight(), templateHeight);
		}
		finally
		{
			reader.close();
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values at report DPI " + reportDpi
			+ ", " + scaleImage.getName() + ", " + rotation.getName() + ":\n" + String.join("\n", errors));
	}

	private byte[] export(Renderable renderer, int reportDpi, ScaleImageEnum scaleImage, RotationEnum rotation) throws JRException
	{
		double pixelsPerPoint = reportDpi / 72d;

		JasperPrint print = new JasperPrint();
		print.setName("PdfRendererWithoutNaturalSize");
		print.setDpi(reportDpi);
		print.setPageWidth(toPixels(PAGE_WIDTH, pixelsPerPoint));
		print.setPageHeight(toPixels(PAGE_HEIGHT, pixelsPerPoint));

		JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
		image.setX(toPixels(IMAGE_POSITION, pixelsPerPoint));
		image.setY(toPixels(IMAGE_POSITION, pixelsPerPoint));
		image.setWidth(toPixels(IMAGE_WIDTH, pixelsPerPoint));
		image.setHeight(toPixels(IMAGE_HEIGHT, pixelsPerPoint));
		image.getLineBox().setPadding(toPixels(PADDING, pixelsPerPoint));
		image.setScaleImage(scaleImage);
		image.setRotation(rotation);
		image.setRenderer(renderer);

		JRBasePrintPage page = new JRBasePrintPage();
		page.addElement(image);
		print.addPage(page);

		ByteArrayOutputStream output = new ByteArrayOutputStream();
		JRPdfExporter exporter = new JRPdfExporter(new SimpleJasperReportsContext());
		exporter.setExporterInput(new SimpleExporterInput(print));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(output));
		exporter.exportReport();
		return output.toByteArray();
	}

	private static int toPixels(double points, double pixelsPerPoint)
	{
		double pixels = points * pixelsPerPoint;
		// the geometry is chosen to be whole pixels at every report DPI tested
		Assert.assertEquals(pixels, Math.rint(pixels), "not a whole number of report pixels");
		return (int)pixels;
	}

	private static void check(List<String> errors, String what, double actual, double expected)
	{
		if (Math.abs(actual - expected) > TOLERANCE)
		{
			errors.add(String.format("%s: %.3f, expected %.3f", what, actual, expected));
		}
	}
}
