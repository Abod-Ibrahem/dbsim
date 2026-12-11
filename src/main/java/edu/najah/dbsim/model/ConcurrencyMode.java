package edu.najah.dbsim.model;

/** The same labels as the PostgreSQL enum concurrency_mode. */
public enum ConcurrencyMode {
    BASIC_2PL, STRICT_2PL, MVCC_SI, MVCC_SSI
}
