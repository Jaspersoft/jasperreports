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
package net.sf.jasperreports.jackson.util;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;

import net.sf.jasperreports.engine.JRPen;
import net.sf.jasperreports.engine.util.JRPenUtil;


/**
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
public class PenSerializer extends StdSerializer<JRPen>
{
	/*
	 * JACKSON-TIP
	 * For some reason, putting this serializer in the JRPen interface does not work.
	 * An infinite recursion (StackOverflowError) through reference chain occurs.
	 */
	private static final long serialVersionUID = 1L;

	public PenSerializer() 
	{
		super((Class<JRPen>)null);
	}

	@Override
	public void serialize(JRPen value, JsonGenerator jgen, SerializerProvider provider) throws IOException 
	{
		jgen.writeObject(value);
	}
	
	@Override
	public boolean isEmpty(SerializerProvider provider, JRPen value) 
	{
		return !JRPenUtil.hasOwnValues(value);
	}
}
