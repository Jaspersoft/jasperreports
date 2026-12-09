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
package net.sf.jasperreports.engine;

import java.awt.Color;

import net.sf.jasperreports.engine.type.OrientationEnum;


/**
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
public interface PrintPageFormat
{

	/**
	 * @return Returns the page width
	 */
	public Integer getPageWidth();
		
	/**
	 * @return Returns the page height.
	 */
	public Integer getPageHeight();
		
	/**
	 * @return Returns the top page margin
	 */
	public Integer getTopMargin();
		
	/**
	 * @return Returns the left page margin
	 */
	public Integer getLeftMargin();
		
	/**
	 * @return Returns the bottom page margin
	 */
	public Integer getBottomMargin();
		
	/**
	 * @return Returns the right page margin
	 */
	public Integer getRightMargin();
		
	/**
	 * Returns the resolution, in dots per inch, in which the dimensions of the pages
	 * described by this page format are expressed.
	 * <p>
	 * Parts of a document can come from reports having different resolutions, so this is
	 * the resolution that applies to the pages of the part, which is not necessarily the
	 * resolution of the document as a whole.
	 */
	public int getDpi();

	/**
	 * Returns the background color of the pages described by this page format,
	 * or <code>null</code> if the pages do not have a background color.
	 * <p>
	 * Parts of a document can come from reports having different page background colors,
	 * so this is the color that applies to the pages of the part, which is not necessarily
	 * the color of the document as a whole.
	 * 
	 * @see JasperPrint#PROPERTY_PAGE_BACKCOLOR
	 */
	public Color getBackcolor();

	/**
	 * Returns the page orientation.
	 */
	public OrientationEnum getOrientation();

}
