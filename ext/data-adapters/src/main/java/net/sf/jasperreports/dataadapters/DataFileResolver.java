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
package net.sf.jasperreports.dataadapters;

import java.util.List;

import net.sf.jasperreports.data.DataFile;
import net.sf.jasperreports.engine.ParameterContributorContext;

/**
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
public class DataFileResolver
{

	private final ParameterContributorContext context;

	public static DataFileResolver instance(ParameterContributorContext context)
	{
		// not caching for now
		return new DataFileResolver(context);
	}

	protected DataFileResolver(ParameterContributorContext context)
	{
		this.context = context;
	}
	
	public DataFileService getService(DataFile dataFile)
	{
		List<DataFileServiceFactory> factories = context.getJasperReportsContext().getExtensions(DataFileServiceFactory.class);
		DataFileService dataService = null;
		if (factories != null)
		{
			for (DataFileServiceFactory factory : factories)
			{
				DataFileService service = factory.createService(context, dataFile);
				if (service != null)
				{
					dataService = service;
					break;
				}
			}
		}
		return dataService;
	}
}
