package com.dogGetDrunk.meetjyou.common.exception

import org.hibernate.exception.JDBCConnectionException
import org.springframework.jdbc.CannotGetJdbcConnectionException
import java.sql.SQLNonTransientConnectionException
import java.sql.SQLRecoverableException
import java.sql.SQLTransientConnectionException

/** Whether no database connection could be had, however Spring or Hibernate wrapped the failure. */
fun Throwable.isDatabaseConnectionFailure(): Boolean {
    val seen = mutableSetOf<Throwable>()
    return generateSequence(this) { it.cause }
        .takeWhile { seen.add(it) }
        .any { it.isConnectionFailureItself() }
}

private fun Throwable.isConnectionFailureItself(): Boolean =
    this is JDBCConnectionException ||
        this is CannotGetJdbcConnectionException ||
        this is SQLTransientConnectionException ||
        this is SQLNonTransientConnectionException ||
        // MySQL reports a lost or refused connection with this type.
        this is SQLRecoverableException
