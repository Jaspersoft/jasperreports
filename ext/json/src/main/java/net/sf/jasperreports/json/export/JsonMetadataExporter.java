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
package net.sf.jasperreports.json.export;

import java.io.Writer;

import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.json.export.schema.JsonMetadataProcessor;
import net.sf.jasperreports.json.export.schema.JsonMetadataWriter;
import net.sf.jasperreports.json.export.schema.MetadataProcessor;


/**
 * @author Narcis Marcu (narcism@users.sourceforge.net)
 */
public class JsonMetadataExporter extends AbstractMetadataExporter {

	public JsonMetadataExporter() {
		super();
	}

	public JsonMetadataExporter(JasperReportsContext jasperReportsContext) {
		super(jasperReportsContext);
	}

	@Override
	protected MetadataProcessor createMetadataProcessor(Writer writer) {
		return new JsonMetadataProcessor(writer);
	}

	@Override
	protected void passConfigToProcessor(MetadataProcessor processor, JsonMetadataReportConfiguration configuration ) {
		((JsonMetadataWriter)processor.getMetadataWriter()).setEscapeMembers(configuration.isEscapeMembers());
	}

}
