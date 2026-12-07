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
package net.sf.jasperreports.json.expression.filter;

import net.sf.jasperreports.json.JRJsonNode;
import net.sf.jasperreports.json.expression.filter.evaluation.FilterExpressionEvaluatorVisitor;

/**
 * @author Narcis Marcu (narcism@users.sourceforge.net)
 */
public class CompoundFilterExpression implements FilterExpression {
	private FilterExpression f1;
	private FilterExpression f2;
	private LOGICAL_OPERATOR logicalOperator;


	public CompoundFilterExpression(FilterExpression f1, FilterExpression f2, LOGICAL_OPERATOR logicalOperator) {
		this.f1 = f1;
		this.f2 = f2;
		this.logicalOperator = logicalOperator;
	}

	@Override
	public boolean evaluate(JRJsonNode jsonNode, FilterExpressionEvaluatorVisitor evaluator) {
		return evaluator.evaluateCompoundFilter(this, jsonNode);
	}

	public FilterExpression getLeft() {
		return f1;
	}

	public FilterExpression getRight() {
		return f2;
	}

	public LOGICAL_OPERATOR getLogicalOperator() {
		return logicalOperator;
	}

	@Override
	public String toString() {
		return "(" + f1 + " " + logicalOperator + " " + f2 + ")";
	}
}
