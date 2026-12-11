package edu.najah.dbsim.service;

import java.util.List;

/** The result of a query, as text. */
public record TableData(List<String> columns, List<List<String>> rows) {
}
