/*
 * JasperReports - Free Java Reporting Library.
 * Copyright (C) 2001 - 2026 Actian Corporation, a division of HCL Software. All rights reserved.
 * http://www.jaspersoft.com
 *
 * Unless you have purchased a commercial license agreement from Jaspersoft,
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
package net.sf.jasperreports.charts.fill;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.awt.geom.Dimension2D;
import java.util.List;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.charts.ChartsTestUtil;
import net.sf.jasperreports.charts.JRChart;
import net.sf.jasperreports.charts.design.JRDesignChart;
import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRLineBox;
import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintFrame;
import net.sf.jasperreports.engine.JRPrintImage;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.convert.ReportConverter;
import net.sf.jasperreports.engine.design.JRDesignStyle;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.renderers.DataRenderable;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.WrappingSvgDataToGraphics2DRenderer;

/**
 * Tests that charts rendered at fill time, as SVG or as a raster, are rendered for the element less its padding,
 * which is the area exporters draw them in, as they draw draw-type charts. The chart's natural size, in 1/72 inch,
 * is then that area, whatever the report DPI. The same holds for the design preview made by the report converter.
 * A chart whose style turns it a quarter is rendered for the swapped area, so that the turned chart fills the element.
 */
public class ChartPaddingTest
{
	private static final String REPORT = "net/sf/jasperreports/charts/fill/ChartPaddingReport.jrxml";
	private static final String CHART_KEY = "chart";

	private static final double SIZE_TOLERANCE = 1e-9;

	@DataProvider
	public Object[][] renderTypesAndDpis()
	{
		return new Object[][] {
			{JRChart.RENDER_TYPE_SVG, 72},
			{JRChart.RENDER_TYPE_SVG, 144},
			{JRChart.RENDER_TYPE_IMAGE, 72},
			{JRChart.RENDER_TYPE_IMAGE, 144},
			};
	}

	@Test(dataProvider = "renderTypesAndDpis")
	public void fill(String renderType, int reportDpi) throws Exception
	{
		JasperDesign design = loadDesign(renderType, reportDpi);
		JasperPrint jasperPrint = ChartsTestUtil.fill(design, new JREmptyDataSource(1));

		JRPrintImage image = findImage(jasperPrint);
		checkNaturalSize(image.getRenderer(), image.getLineBox(), image.getWidth(), image.getHeight(), reportDpi,
			renderType + " at " + reportDpi);
	}

	@Test(dataProvider = "renderTypesAndDpis")
	public void convert(String renderType, int reportDpi) throws Exception
	{
		JasperDesign design = loadDesign(renderType, reportDpi);
		JasperPrint jasperPrint = new ReportConverter(DefaultJasperReportsContext.getInstance(), design, false).getJasperPrint();

		JRPrintImage image = findImage(jasperPrint);
		checkNaturalSize(image.getRenderer(), image.getLineBox(), image.getWidth(), image.getHeight(), reportDpi,
			"converted " + renderType + " at " + reportDpi);
	}

	@DataProvider
	public Object[][] renderTypes()
	{
		return new Object[][] {{JRChart.RENDER_TYPE_SVG}, {JRChart.RENDER_TYPE_IMAGE}};
	}

	/**
	 * A padding wider than the element leaves no area to draw in, as in the exporters; the chart still fills,
	 * with an empty natural width.
	 */
	@Test(dataProvider = "renderTypes")
	public void paddingWiderThanElement(String renderType) throws Exception
	{
		JasperDesign design = loadDesign(renderType, JasperPrint.DEFAULT_REPORT_DPI);
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, CHART_KEY);
		chart.getLineBox().setLeftPadding(chart.getWidth());
		JasperPrint jasperPrint = ChartsTestUtil.fill(design, new JREmptyDataSource(1));

		Dimension2D dimension = getNaturalSize(findImage(jasperPrint).getRenderer(), renderType);
		assertEquals(dimension.getWidth(), 0, SIZE_TOLERANCE, renderType + ": natural width");
		assertEquals(dimension.getHeight(), chart.getHeight() - 2 - 10, SIZE_TOLERANCE, renderType + ": natural height");
	}

	@DataProvider
	public Object[][] renderTypesAndRotations()
	{
		return new Object[][] {
			{JRChart.RENDER_TYPE_SVG, RotationEnum.NONE},
			{JRChart.RENDER_TYPE_SVG, RotationEnum.LEFT},
			{JRChart.RENDER_TYPE_SVG, RotationEnum.RIGHT},
			{JRChart.RENDER_TYPE_SVG, RotationEnum.UPSIDE_DOWN},
			{JRChart.RENDER_TYPE_IMAGE, RotationEnum.NONE},
			{JRChart.RENDER_TYPE_IMAGE, RotationEnum.LEFT},
			{JRChart.RENDER_TYPE_IMAGE, RotationEnum.RIGHT},
			{JRChart.RENDER_TYPE_IMAGE, RotationEnum.UPSIDE_DOWN},
			};
	}

	/**
	 * The rotation comes from the chart's style, the only way a chart gets one; the printed image carries it,
	 * and the chart is rendered for the area turned with it.
	 */
	@Test(dataProvider = "renderTypesAndRotations")
	public void rotation(String renderType, RotationEnum rotation) throws Exception
	{
		int reportDpi = 144;
		JasperDesign design = loadDesign(renderType, reportDpi);
		JRDesignStyle style = new JRDesignStyle();
		style.setName("rotated");
		style.setRotation(rotation);
		design.addStyle(style);
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, CHART_KEY);
		chart.setStyle(style);
		JasperPrint jasperPrint = ChartsTestUtil.fill(design, new JREmptyDataSource(1));

		JRPrintImage image = findImage(jasperPrint);
		String label = renderType + " " + rotation.getName();
		assertEquals(image.getRotation(), rotation, label + ": rotation");

		Dimension2D dimension = getNaturalSize(image.getRenderer(), label);
		double pointsPerPixel = (double) JasperPrint.DEFAULT_REPORT_DPI / reportDpi;
		double width = (image.getWidth() - 6 - 14) * pointsPerPixel;
		double height = (image.getHeight() - 2 - 10) * pointsPerPixel;
		boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
		assertEquals(dimension.getWidth(), swapped ? height : width, SIZE_TOLERANCE, label + ": natural width");
		assertEquals(dimension.getHeight(), swapped ? width : height, SIZE_TOLERANCE, label + ": natural height");
	}

	private static JasperDesign loadDesign(String renderType, int reportDpi) throws Exception
	{
		JasperDesign design = ChartsTestUtil.loadDesign(REPORT);
		design.setDpi(reportDpi);
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, CHART_KEY);
		chart.setRenderType(renderType);
		return design;
	}

	private static JRPrintImage findImage(JasperPrint jasperPrint)
	{
		JRPrintImage image = findImage(jasperPrint.getPages().get(0).getElements());
		assertNotNull(image, "chart image not found");
		return image;
	}

	private static JRPrintImage findImage(List<JRPrintElement> elements)
	{
		for (JRPrintElement element : elements)
		{
			if (element instanceof JRPrintImage)
			{
				return (JRPrintImage) element;
			}
			if (element instanceof JRPrintFrame)
			{
				JRPrintImage image = findImage(((JRPrintFrame) element).getElements());
				if (image != null)
				{
					return image;
				}
			}
		}
		return null;
	}

	private static void checkNaturalSize(Renderable renderer, JRLineBox box, int width, int height, int reportDpi, String label)
		throws Exception
	{
		// the padding differs on each side, so a side taken for another shows
		assertEquals(box.getLeftPadding().intValue(), 6, label + ": left padding");
		assertEquals(box.getRightPadding().intValue(), 14, label + ": right padding");
		assertEquals(box.getTopPadding().intValue(), 2, label + ": top padding");
		assertEquals(box.getBottomPadding().intValue(), 10, label + ": bottom padding");

		Dimension2D dimension = getNaturalSize(renderer, label);

		double pointsPerPixel = (double) JasperPrint.DEFAULT_REPORT_DPI / reportDpi;
		assertEquals(dimension.getWidth(), (width - 6 - 14) * pointsPerPixel, SIZE_TOLERANCE, label + ": natural width");
		assertEquals(dimension.getHeight(), (height - 2 - 10) * pointsPerPixel, SIZE_TOLERANCE, label + ": natural height");
	}

	/**
	 * The natural size exporters read: a raster chart states it, an SVG chart's is read from its width and height.
	 */
	private static Dimension2D getNaturalSize(Renderable renderer, String label) throws Exception
	{
		JasperReportsContext context = DefaultJasperReportsContext.getInstance();
		Dimension2D dimension;
		if (renderer instanceof DimensionRenderable)
		{
			dimension = ((DimensionRenderable) renderer).getDimension(context);
		}
		else
		{
			assertTrue(renderer instanceof DataRenderable, label + ": unexpected renderer " + renderer);
			dimension = new WrappingSvgDataToGraphics2DRenderer((DataRenderable) renderer).getDimension(context);
		}
		assertNotNull(dimension, label + ": no natural size");
		return dimension;
	}
}
