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

import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.fill.BaseReportFiller;

/**
 * Event triggered by the master report filler when the report fill ends.
 * 
 * <p>
 * The event is triggered both when the fill completes successfully and when it fails
 * or is canceled.
 * </p>
 * 
 */
public class ReportFillEndedEvent extends ReportFillEvent
{

	private final boolean success;

	public ReportFillEndedEvent(BaseReportFiller filler, boolean success)
	{
		super(filler);
		
		this.success = success;
	}

	/**
	 * Determines whether the report fill has completed successfully.
	 * 
	 * @return <code>true</code> if the fill completed successfully, 
	 * <code>false</code> if it failed or was canceled
	 */
	public boolean isSuccess()
	{
		return success;
	}

	/**
	 * Returns the generated report.
	 * 
	 * <p>
	 * If the fill did not complete successfully, the returned object might contain an incomplete report.
	 * </p>
	 * 
	 * @return the generated report
	 */
	public JasperPrint getJasperPrint()
	{
		return getFiller().getJasperPrint();
	}

}
