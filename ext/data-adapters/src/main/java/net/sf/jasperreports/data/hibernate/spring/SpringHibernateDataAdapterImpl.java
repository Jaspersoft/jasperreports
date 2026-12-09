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
package net.sf.jasperreports.data.hibernate.spring;

import com.fasterxml.jackson.annotation.JsonRootName;

import net.sf.jasperreports.dataadapters.AbstractDataAdapter;

/**
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */

@JsonRootName(value = "springHibernateDataAdapter")
public class SpringHibernateDataAdapterImpl extends AbstractDataAdapter
		implements SpringHibernateDataAdapter {
	private String springConfig;
	private String beanId;

	@Override
	public String getSpringConfig() {
		return springConfig;
	}

	@Override
	public void setSpringConfig(String springConfig) {
		this.springConfig = springConfig;
	}

	@Override
	public String getBeanId() {
		return beanId;
	}

	@Override
	public void setBeanId(String beanId) {
		this.beanId = beanId;
	}

}
