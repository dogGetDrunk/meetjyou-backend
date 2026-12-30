package com.dogGetDrunk.meetjyou.common.exception

import org.hibernate.exception.ConstraintViolationException
import org.springframework.dao.DataIntegrityViolationException

/**
 * The violated constraint's name, or null when the cause carries none. MySQL reports it as
 * "table.index" (e.g. "user.uk_user_nickname"), so the table prefix is dropped. H2, the test database,
 * reports the index behind the constraint in upper case ("PUBLIC.UK_USER_NICKNAME_INDEX_3"); reading that
 * form too lets H2 tests see the same name as MySQL.
 */
fun DataIntegrityViolationException.violatedConstraintName(): String? =
    (cause as? ConstraintViolationException)?.constraintName
        ?.substringAfterLast('.')
        ?.let { name -> H2_UNIQUE_INDEX.matchEntire(name)?.groupValues?.get(1)?.lowercase() ?: name }

// Upper case only: a MySQL name, always lower case in our migrations, never matches.
private val H2_UNIQUE_INDEX = Regex("([A-Z0-9_]+)_INDEX_[0-9A-F]+")
