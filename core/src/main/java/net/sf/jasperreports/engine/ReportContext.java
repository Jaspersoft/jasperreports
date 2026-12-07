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


import java.util.Map;

/**
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
public interface ReportContext
{
	public static final String REQUEST_PARAMETER_APPLICATION_DOMAIN = "jr_app_domain";

	/**
	 *
	 */
	public String getId();

	/**
	 *
	 */
	public Object getParameterValue(String parameterName);

	/**
	 *
	 */
	public void setParameterValue(String parameterName, Object value);

	/**
	 *
	 */
	public boolean containsParameter(String parameterName);

	/**
	 *
	 */
	public Map<String, Object> getParameterValues();
	
	public Object removeParameterValue(String parameterName);
	
	public void clearParameterValues();
	
}
