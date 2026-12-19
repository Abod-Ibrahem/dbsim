package edu.najah.dbsim.service;

import java.util.List;

public record TableData(List<String> columns, List<List<String>> rows) {
}
