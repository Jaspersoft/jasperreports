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
package net.sf.jasperreports.engine.fill.events;

import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.fill.BaseReportFiller;
import net.sf.jasperreports.engine.util.PrintElementCounts;

/**
 * Event triggered when an element is placed on a page of the generated report.
 * 
 * <p>
 * The event is triggered once for each top level element of the bands placed on report pages,
 * by the master report filler and by the fillers of book parts.
 * Elements produced by subreports, tables and other subreport based components are reported
 * when the parent places them on a report page, and not when the subreport fills them.
 * Elements that are filled and then discarded, for instance when a band is moved to a new page,
 * are not reported.
 * </p>
 * 
 * <p>
 * Elements nested inside frames are not reported individually,
 * {@link #getDeepElementCount()} can be used to count them.
 * Elements that are moved between pages after being placed (for instance due to group keep together)
 * are not reported again.
 * </p>
 * 
 */
public class PrintElementAddedEvent extends ReportFillEvent
{

	private final JRPrintElement element;
	
	private int deepElementCount = -1;

	public PrintElementAddedEvent(BaseReportFiller filler, JRPrintElement element)
	{
		super(filler);
		
		this.element = element;
	}

	/**
	 * Returns the element that was placed on a report page.
	 * 
	 * @return the print element
	 */
	public JRPrintElement getElement()
	{
		return element;
	}

	/**
	 * Returns the number of print elements represented by the element, including itself and all
	 * the elements nested in frames.
	 * 
	 * <p>
	 * Virtualized frame contents are counted without being loaded from the virtualizer.
	 * </p>
	 * 
	 * @return the deep element count of the element
	 */
	public int getDeepElementCount()
	{
		// the event is created and consumed on the filling thread
		if (deepElementCount < 0)
		{
			deepElementCount = PrintElementCounts.of(element).getTotalDeepSize();
		}
		return deepElementCount;
	}
	
}
