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
package net.sf.jasperreports.olap.olap4j;

import java.util.HashMap;
import java.util.Map;

import org.olap4j.metadata.Member;


/**
 * @author swood
 */
public class Olap4jFactory
{
	
	private final Map<String, Olap4jMember> members;
	
	public Olap4jFactory()
	{
		members = new HashMap<>();
	}
	
	public Olap4jMember createMember(Member member)
	{
		Olap4jMember olap4jMember;
		if (member == null)
		{
			olap4jMember = null;
		}
		else
		{
			String key = member.getUniqueName();
			olap4jMember = members.get(key);
			if (olap4jMember == null) // computeIfAbsent is not appropriate due to recursiveness in Olap4jMember constructor
			{
				olap4jMember = new Olap4jMember(member, this);
				members.put(key, olap4jMember);
			}
		}
		return olap4jMember;
	}
	
}
