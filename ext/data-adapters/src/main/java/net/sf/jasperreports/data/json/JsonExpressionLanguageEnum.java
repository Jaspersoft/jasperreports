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
package net.sf.jasperreports.data.json;

import com.fasterxml.jackson.annotation.JsonValue;

import net.sf.jasperreports.engine.type.EnumUtil;
import net.sf.jasperreports.engine.type.NamedEnum;

/**
 * @author Narcis Marcu (narcism@users.sourceforge.net)
 */
public enum JsonExpressionLanguageEnum implements NamedEnum {

	/**
	 * The first JSON expression language implementation
	 */
	JSON("json"),

	/**
	 * The JSON QL expression language implementation
	 */
	JSONQL("jsonql");


	private final transient String name;


	JsonExpressionLanguageEnum(String name) {
		this.name = name;
	}

	@Override
	@JsonValue
	public String getName() {
		return name;
	}

	public static JsonExpressionLanguageEnum getByName(String name) {
		return EnumUtil.getEnumByName(values(), name);
	}
}
