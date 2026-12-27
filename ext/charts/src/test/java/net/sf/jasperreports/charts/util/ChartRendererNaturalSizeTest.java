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
package net.sf.jasperreports.charts.util;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Dimension2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import javax.imageio.ImageIO;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.Plot;
import org.jfree.chart.plot.PlotRenderingInfo;
import org.jfree.chart.plot.PlotState;
import org.jfree.chart.ui.RectangleInsets;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.renderers.DataRenderable;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.RenderersCache;
import net.sf.jasperreports.renderers.WrappingSvgDataToGraphics2DRenderer;

/**
 * Tests that charts rendered at fill time, as SVG or as a raster, have the chart area as natural size, in 1/72 inch,
 * as exporters read a natural size, whatever the report DPI and the image DPI.
 * The chart is drawn for the element, so in CLIP it must fill the element, as a draw-type chart does.
 */
public class ChartRendererNaturalSizeTest
{
	// the element, in points
	private static final double WIDTH = 120;
	private static final double HEIGHT = 78;
	// the chart's red corner, in chart units, which are points
	private static final double MARKER = 9;

	// the SVG size is written exactly; the raster rounds its pixels, and its marker is measured in whole pixels
	private static final double SIZE_TOLERANCE = 1e-9;
	private static final double MARKER_TOLERANCE = 0.02;

	/**
	 * Black, with a MARKER sized red square in its top-left corner, in the chart's own units.
	 */
	private static class MarkerPlot extends Plot
	{
		private static final long serialVersionUID = 1L;

		@Override
		public String getPlotType()
		{
			return "Marker";
		}

		@Override
		public void draw(Graphics2D grx, Rectangle2D area, Point2D anchor, PlotState parentState, PlotRenderingInfo info)
		{
			grx.setColor(Color.BLACK);
			grx.fill(area);
			grx.setColor(Color.RED);
			grx.fill(new Rectangle2D.Double(area.getX(), area.getY(), MARKER, MARKER));
		}
	}

	@DataProvider
	public Object[][] reportDpis()
	{
		return new Object[][] {{72}, {96}, {144}};
	}

	@DataProvider
	public Object[][] reportAndImageDpis()
	{
		return new Object[][] {{72, null}, {96, null}, {144, null}, {72, 300}, {144, 300}};
	}

	/**
	 * The SVG's width and height, which readers take as its natural size in 1/72 inch, are the element's size in points,
	 * and the chart is drawn at that size: the marker keeps its size in points.
	 */
	@Test(dataProvider = "reportDpis")
	public void svg(int reportDpi) throws Exception
	{
		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		Renderable renderer = new SvgChartRendererFactory().getRenderable(context, chart(), null, element(reportDpi), reportDpi);

		WrappingSvgDataToGraphics2DRenderer svgRenderer = new WrappingSvgDataToGraphics2DRenderer((DataRenderable)renderer);
		checkDimension(svgRenderer.getDimension(context), "svg at " + reportDpi);

		// drawn at 4 pixels per point
		int scale = 4;
		BufferedImage image = new BufferedImage((int)(WIDTH * scale), (int)(HEIGHT * scale), BufferedImage.TYPE_INT_ARGB);
		Graphics2D grx = image.createGraphics();
		svgRenderer.render(context, grx, new Rectangle2D.Double(0, 0, image.getWidth(), image.getHeight()));
		grx.dispose();
		checkDrawing(image, scale, "svg at " + reportDpi);
	}

	/**
	 * The raster states the element's size in points as natural size, whatever its pixel count, which follows
	 * the image DPI, and so does the wrapper exporters draw it through. The chart is drawn over the whole raster.
	 */
	@Test(dataProvider = "reportAndImageDpis")
	public void image(int reportDpi, Integer imageDpi) throws Exception
	{
		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		if (imageDpi != null)
		{
			context.setProperty(Renderable.PROPERTY_IMAGE_DPI, String.valueOf(imageDpi));
		}
		Renderable renderer = new ImageChartRendererFactory().getRenderable(context, chart(), null, element(reportDpi), reportDpi);
		String label = "image at " + reportDpi + ", image dpi " + imageDpi;

		assertTrue(renderer instanceof DimensionRenderable, label + ": no natural size");
		checkDimension(((DimensionRenderable)renderer).getDimension(context), label);

		Graphics2DRenderable grxRenderer = new RenderersCache(context).getGraphics2DRenderable(renderer);
		assertTrue(grxRenderer instanceof DimensionRenderable, label + ": no natural size when wrapped");
		checkDimension(((DimensionRenderable)grxRenderer).getDimension(context), label + ", wrapped");

		BufferedImage raster = ImageIO.read(new ByteArrayInputStream(((DataRenderable)renderer).getData(context)));
		double pixelsPerPoint = (imageDpi == null ? reportDpi : imageDpi) / (double)JasperPrint.DEFAULT_REPORT_DPI;
		assertEquals(raster.getWidth(), (int)(WIDTH * pixelsPerPoint), label + ": raster width");
		assertEquals(raster.getHeight(), (int)(HEIGHT * pixelsPerPoint), label + ": raster height");
		checkDrawing(raster, pixelsPerPoint, label);
	}

	private static JFreeChart chart()
	{
		MarkerPlot plot = new MarkerPlot();
		plot.setInsets(RectangleInsets.ZERO_INSETS);
		plot.setOutlineVisible(false);
		JFreeChart chart = new JFreeChart(null, null, plot, false);
		chart.setPadding(RectangleInsets.ZERO_INSETS);
		chart.setBorderVisible(false);
		chart.setBackgroundPaint(null);
		return chart;
	}

	/**
	 * The element, in report pixels, as JRFillChart gives it to the factories.
	 */
	private static Rectangle2D element(int reportDpi)
	{
		double scale = reportDpi / (double)JasperPrint.DEFAULT_REPORT_DPI;
		return new Rectangle2D.Double(0, 0, WIDTH * scale, HEIGHT * scale);
	}

	private static void checkDimension(Dimension2D dimension, String label)
	{
		assertEquals(dimension.getWidth(), WIDTH, SIZE_TOLERANCE, label + ": natural width");
		assertEquals(dimension.getHeight(), HEIGHT, SIZE_TOLERANCE, label + ": natural height");
	}

	/**
	 * The image covers the whole chart: black up to its bottom-right pixel, with the marker in the top-left corner,
	 * MARKER points wide at the given number of pixels per point.
	 */
	private static void checkDrawing(BufferedImage image, double pixelsPerPoint, String label)
	{
		assertTrue(isColor(image.getRGB(image.getWidth() - 1, image.getHeight() - 1), Color.BLACK), label + ": bottom-right pixel not black");
		assertTrue(isColor(image.getRGB(0, 0), Color.RED), label + ": top-left pixel not red");

		int markerWidth = 0;
		while (markerWidth < image.getWidth() && isColor(image.getRGB(markerWidth, 0), Color.RED))
		{
			markerWidth++;
		}
		int markerHeight = 0;
		while (markerHeight < image.getHeight() && isColor(image.getRGB(0, markerHeight), Color.RED))
		{
			markerHeight++;
		}
		assertEquals(markerWidth / pixelsPerPoint / MARKER, 1, MARKER_TOLERANCE, label + ": marker width, as a fraction of " + MARKER + " pt");
		assertEquals(markerHeight / pixelsPerPoint / MARKER, 1, MARKER_TOLERANCE, label + ": marker height, as a fraction of " + MARKER + " pt");
	}

	/**
	 * Whether a pixel is mostly the given color, as antialiased edges are only partly.
	 */
	private static boolean isColor(int argb, Color color)
	{
		Color pixel = new Color(argb, true);
		return pixel.getAlpha() > 127
			&& Math.abs(pixel.getRed() - color.getRed()) < 128
			&& Math.abs(pixel.getGreen() - color.getGreen()) < 128
			&& Math.abs(pixel.getBlue() - color.getBlue()) < 128;
	}
}
