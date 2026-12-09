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
package net.sf.jasperreports.renderers;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Dimension2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRConstants;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.util.SimpleDimension2D;

/**
 * Tests that {@link AbstractRenderToImageDataRenderer#getData(JasperReportsContext)} draws
 * the image at its natural size and fills the whole raster with it, rather than drawing into
 * a rectangle truncated to whole points, which left a transparent strip on the right and bottom.
 */
public class RenderToImageDataRasterTest
{
	/**
	 * Fills the rectangle it is asked to draw into, and records it.
	 */
	private static class FillingRenderer extends AbstractRenderToImageDataRenderer
	{
		private static final long serialVersionUID = JRConstants.SERIAL_VERSION_UID;

		private final Dimension2D dimension;
		private final Color backcolor;
		private Rectangle2D renderedRectangle;

		FillingRenderer(Dimension2D dimension, Color backcolor)
		{
			this.dimension = dimension;
			this.backcolor = backcolor;
		}

		@Override
		public Dimension2D getDimension(JasperReportsContext jasperReportsContext)
		{
			return dimension;
		}

		@Override
		protected Color getBackcolor()
		{
			return backcolor;
		}

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			renderedRectangle = rectangle;
			// with a backcolor, the background alone must cover the raster
			if (backcolor == null)
			{
				grx.setColor(Color.BLACK);
				grx.fill(rectangle);
			}
		}
	}

	@DataProvider
	public Object[][] sizes()
	{
		return new Object[][] {
			// width, height, image DPI
			{50.6, 30.3, 72},
			{50.6, 30.3, 300},
			// just under whole points at a high DPI: the worst case for truncation
			{49.95, 29.95, 600},
			{120, 80, 300},
		};
	}

	@Test(dataProvider = "sizes")
	public void drawingFillsRaster(double width, double height, int dpi) throws JRException, IOException
	{
		check(width, height, dpi, null);
	}

	@Test(dataProvider = "sizes")
	public void backcolorFillsRaster(double width, double height, int dpi) throws JRException, IOException
	{
		check(width, height, dpi, Color.RED);
	}

	private void check(double width, double height, int dpi, Color backcolor) throws JRException, IOException
	{
		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		context.setProperty(Renderable.PROPERTY_IMAGE_DPI, String.valueOf(dpi));

		FillingRenderer renderer = new FillingRenderer(new SimpleDimension2D(width, height), backcolor);
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(renderer.getData(context)));

		double scale = dpi / 72d;
		Assert.assertEquals(image.getWidth(), Math.round(scale * width), "raster width");
		Assert.assertEquals(image.getHeight(), Math.round(scale * height), "raster height");

		if (backcolor == null)
		{
			Rectangle2D rectangle = renderer.renderedRectangle;
			Assert.assertEquals(rectangle.getX(), 0d, "x");
			Assert.assertEquals(rectangle.getY(), 0d, "y");
			Assert.assertEquals(rectangle.getWidth(), width, "rendered width");
			Assert.assertEquals(rectangle.getHeight(), height, "rendered height");
		}

		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				int alpha = image.getRGB(x, y) >>> 24;
				if (alpha != 0xff)
				{
					Assert.fail("pixel " + x + "," + y + " of " + image.getWidth() + "x" + image.getHeight()
						+ " has alpha " + alpha);
				}
			}
		}
	}
}
