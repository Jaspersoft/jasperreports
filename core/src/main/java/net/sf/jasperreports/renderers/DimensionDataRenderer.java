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

import java.awt.geom.Dimension2D;
import java.util.List;

import net.sf.jasperreports.engine.JRConstants;
import net.sf.jasperreports.engine.JRPrintImageAreaHyperlink;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.util.SimpleDimension2D;


/**
 * Image data that states its natural size, in 1/72 inch, rather than letting it be read from the data.
 * Used for rasters whose pixel count follows an image DPI other than 72, such as charts rendered at fill time
 * as images and rasterized renderers reloaded from a JRPXML file.
 *
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
public class DimensionDataRenderer extends SimpleDataRenderer implements DimensionRenderable
{
	private static final long serialVersionUID = JRConstants.SERIAL_VERSION_UID;

	private final double width;
	private final double height;

	/**
	 * @param width the natural width, in 1/72 inch
	 * @param height the natural height, in 1/72 inch
	 */
	public DimensionDataRenderer(byte[] data, List<JRPrintImageAreaHyperlink> areaHyperlinks, double width, double height)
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
