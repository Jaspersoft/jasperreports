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

import java.awt.geom.Dimension2D;
import java.util.List;

import net.sf.jasperreports.engine.JRConstants;
import net.sf.jasperreports.engine.JRPrintImageAreaHyperlink;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.util.SimpleDimension2D;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.SimpleDataRenderer;


/**
 * The raster of a chart rendered at fill time. Its pixel count follows the image DPI, so it states its natural size,
 * that of the chart area in 1/72 inch, rather than letting exporters take the pixel count as one.
 *
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
class ImageChartRendererImpl extends SimpleDataRenderer implements DimensionRenderable
{
	private static final long serialVersionUID = JRConstants.SERIAL_VERSION_UID;

	private final double width;
	private final double height;

	ImageChartRendererImpl(byte[] data, List<JRPrintImageAreaHyperlink> areaHyperlinks, double width, double height)
	{
		super(data, areaHyperlinks);

		this.width = width;
		this.height = height;
	}

	@Override
	public Dimension2D getDimension(JasperReportsContext jasperReportsContext)
	{
		return new SimpleDimension2D(width, height);
	}
}
