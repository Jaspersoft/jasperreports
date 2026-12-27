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
package net.sf.jasperreports.engine.export.imagegrid;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.export.JRGraphics2DExporter;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Configuration;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleGraphics2DExporterOutput;
import net.sf.jasperreports.export.SimpleGraphics2DReportConfiguration;

/**
 * Checks the image grid drawn by the Graphics2D exporter, by measuring the pixels of each page drawn at
 * 4 pixels per point: in each element, the bounds of the black and red pixels are the symbol, those of the red
 * pixels its marker.
 */
public class Graphics2DImageGridTest
{
	// image pixels per point; the Graphics2D exporter scales report pixels to points itself
	private static final int ZOOM = 4;

	// a pixel is 0.25 pt; antialiased and interpolated edges count from half coverage, so they are within a pixel
	private static final double TOLERANCE = 0.5;

	// the search area in each element: inside its border, around its available area
	private static final double INSET = 1;

	@DataProvider
	public Object[][] configurations()
	{
		return ImageGrid.configurationData();
	}

	@Test(dataProvider = "configurations")
	public void imageGrid(Configuration configuration) throws JRException
	{
		JasperPrint print = ImageGrid.getPrint(configuration);
		int width = (int) Math.round(ImageGrid.PAGE_WIDTH * ZOOM);
		int height = (int) Math.round(ImageGrid.PAGE_HEIGHT * ZOOM);
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);

		Map<Cell, Observation> observations = new HashMap<>();
		for (int page = 0; page < print.getPages().size(); page++)
		{
			Graphics2D grx = image.createGraphics();
			try
			{
				grx.setColor(Color.WHITE);
				grx.fillRect(0, 0, width, height);
				grx.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				JRGraphics2DExporter exporter = new JRGraphics2DExporter(ImageGrid.context(configuration));
				exporter.setExporterInput(new SimpleExporterInput(print));
				SimpleGraphics2DExporterOutput output = new SimpleGraphics2DExporterOutput();
				output.setGraphics2D(grx);
				exporter.setExporterOutput(output);
				SimpleGraphics2DReportConfiguration reportConfiguration = new SimpleGraphics2DReportConfiguration();
				reportConfiguration.setPageIndex(page);
				reportConfiguration.setZoomRatio((float) ZOOM);
				exporter.setConfiguration(reportConfiguration);
				exporter.exportReport();
			}
			finally
			{
				grx.dispose();
			}

			for (Cell cell : ImageGrid.getCells())
			{
				if (cell.getPage() == page)
				{
					observations.put(cell, measure(image, cell));
				}
			}
		}

		List<String> errors = ImageGrid.compare(observations, TOLERANCE);
		ImageGrid.assertNoErrors("Graphics2D", configuration, errors);
	}

	private static Observation measure(BufferedImage image, Cell cell)
	{
		int x0 = (int) Math.round((cell.getX() + INSET) * ZOOM);
		int y0 = (int) Math.round((cell.getY() + INSET) * ZOOM);
		int x1 = (int) Math.round((cell.getX() + ImageGrid.BOX_WIDTH - INSET) * ZOOM);
		int y1 = (int) Math.round((cell.getY() + ImageGrid.BOX_HEIGHT - INSET) * ZOOM);

		int[] symbol = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		int[] marker = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		for (int y = y0; y < y1; y++)
		{
			for (int x = x0; x < x1; x++)
			{
				int rgb = image.getRGB(x, y);
				int r = (rgb >> 16) & 0xff;
				int g = (rgb >> 8) & 0xff;
				int b = rgb & 0xff;
				boolean red = r > 150 && g < 110 && b < 110;
				boolean dark = r < 128 && g < 128 && b < 128;
				if (red || dark)
				{
					extend(symbol, x, y);
				}
				if (red)
				{
					extend(marker, x, y);
				}
			}
		}

		Observation observation = new Observation();
		observation.addFill(toPoints(symbol, cell), false);
		observation.addFill(toPoints(marker, cell), true);
		return observation;
	}

	private static void extend(int[] bounds, int x, int y)
	{
		bounds[0] = Math.min(bounds[0], x);
		bounds[1] = Math.min(bounds[1], y);
		bounds[2] = Math.max(bounds[2], x + 1);
		bounds[3] = Math.max(bounds[3], y + 1);
	}

	private static Rectangle2D toPoints(int[] bounds, Cell cell)
	{
		if (bounds[0] == Integer.MAX_VALUE)
		{
			return null;
		}
		double left = (double) bounds[0] / ZOOM - cell.getX();
		double top = (double) bounds[1] / ZOOM - cell.getY();
		return new Rectangle2D.Double(left, top, (double) (bounds[2] - bounds[0]) / ZOOM, (double) (bounds[3] - bounds[1]) / ZOOM);
	}
}
