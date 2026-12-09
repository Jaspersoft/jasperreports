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
package net.sf.jasperreports.okapi;

import net.sf.jasperreports.engine.type.EnumUtil;
import net.sf.jasperreports.engine.type.NamedEnum;


/**
 * The MaxiCode mode.
 * 
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
public enum MaxiCodeModeEnum implements NamedEnum
{
	/**
	 * Mode 2, structured carrier message with a numeric postal code (US domestic).
	 */
	MODE2("Mode2"),

	/**
	 * Mode 3, structured carrier message with an alphanumeric postal code (international).
	 */
	MODE3("Mode3"),

	/**
	 * Mode 4, standard symbol.
	 */
	MODE4("Mode4"),

	/**
	 * Mode 5, full enhanced error correction.
	 */
	MODE5("Mode5"),

	/**
	 * Mode 6, reader programming.
	 */
	MODE6("Mode6");

	/**
	 *
	 */
	private final transient String name;

	private MaxiCodeModeEnum(String name)
	{
		this.name = name;
	}

	@Override
	public String getName()
	{
		return name;
	}

	/**
	 *
	 */
	public static MaxiCodeModeEnum getByName(String name)
	{
		return EnumUtil.getEnumByName(values(), name);
	}
}
