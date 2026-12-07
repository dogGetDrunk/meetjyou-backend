package com.dogGetDrunk.meetjyou.loadtestdata

import java.io.PrintStream
import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties
import kotlin.system.exitProcess

const val ENV_URL = "LOADTEST_DB_URL"
const val ENV_USER = "LOADTEST_DB_USER"
const val ENV_PASSWORD = "LOADTEST_DB_PASSWORD"

private const val DEFAULT_PARTIES_PER_TX = 50
private const val DEFAULT_USERS_PER_TX = 200
private const val DEFAULT_GROUPS_PER_TX = 25
private const val OPTION_PREFIX = "--"

private val USAGE = """
    usage: loadtestData [plan | seed | cleanup] [options]
      plan                                   print what cleanup would delete (default, writes nothing)
      seed --users N [--messages-per-party M] [--groups-per-tx G] --confirm <database>
                                             N: positive multiple of ${SeedShape.GROUP_SIZE}
      cleanup [--parties-per-tx P] [--users-per-tx U] --confirm <database>
    connection: $ENV_URL, $ENV_USER, $ENV_PASSWORD
    --confirm must name the connected database; without it seed and cleanup write nothing.
""".trimIndent()

fun main(args: Array<String>) {
    exitProcess(LoadtestDataCli.run(args.toList(), System.getenv(), System.out))
}

private class UsageException(message: String) : RuntimeException(message)

private fun usageError(message: String): Nothing = throw UsageException(message)

private enum class Command(val cliName: String, val writes: Boolean) {
    PLAN("plan", false),
    SEED("seed", true),
    CLEANUP("cleanup", true),
}

private class CliArgs(val command: Command, private val options: Map<String, String>) {
    fun string(name: String): String? = options[name]

    fun int(name: String, default: Int? = null): Int {
        val raw = options[name] ?: return default ?: usageError("--$name is required")
        return raw.toIntOrNull()?.takeIf { it > 0 } ?: usageError("--$name must be a positive number: $raw")
    }
}

/** Entry point that returns an exit code instead of exiting, so tests can drive it. */
object LoadtestDataCli {
    fun run(args: List<String>, env: Map<String, String>, out: PrintStream): Int =
        try {
            val parsed = parse(args)
            connect(env).use { connection -> execute(parsed, connection, out) }
        } catch (e: UsageException) {
            out.println("error: ${e.message}")
            out.println(USAGE)
            ExitCode.USAGE
        }

    private fun execute(args: CliArgs, connection: Connection, out: PrintStream): Int {
        val sql = SqlCatalog.load()
        if (args.command.writes && !isConfirmed(args, connection, sql, out)) return ExitCode.REFUSED
        return when (args.command) {
            Command.PLAN -> Planner(connection, sql, out).run()
            Command.SEED -> Seeder(connection, sql, out, seedOptions(args)).run()
            Command.CLEANUP -> Cleaner(connection, sql, out, cleanupOptions(args)).run()
        }
    }

    // Naming the database on the command line keeps a command meant for one database off another.
    private fun isConfirmed(args: CliArgs, connection: Connection, sql: SqlCatalog, out: PrintStream): Boolean {
        val database = connection.queryStrings(sql["current-database"]).single()
        val confirmed = args.string("confirm") == database
        if (!confirmed) out.println("refused: pass --confirm $database to ${args.command.cliName} it. Nothing written")
        return confirmed
    }

    private fun seedOptions(args: CliArgs): SeedOptions {
        val users = args.int("users")
        if (users % SeedShape.GROUP_SIZE != 0 || users > SeedShape.MAX_USERS) {
            usageError("--users must be a multiple of ${SeedShape.GROUP_SIZE}, at most ${SeedShape.MAX_USERS}")
        }
        return SeedOptions(
            users = users,
            messagesPerParty = args.int("messages-per-party", SeedShape.DEFAULT_MESSAGES_PER_PARTY),
            groupsPerTx = args.int("groups-per-tx", DEFAULT_GROUPS_PER_TX),
        )
    }

    private fun cleanupOptions(args: CliArgs): CleanupOptions = CleanupOptions(
        partiesPerTx = args.int("parties-per-tx", DEFAULT_PARTIES_PER_TX),
        usersPerTx = args.int("users-per-tx", DEFAULT_USERS_PER_TX),
    )

    private fun parse(args: List<String>): CliArgs {
        val name = args.firstOrNull()?.takeUnless { it.startsWith(OPTION_PREFIX) } ?: Command.PLAN.cliName
        val command = Command.entries.firstOrNull { it.cliName == name } ?: usageError("unknown command: $name")
        val rest = if (args.firstOrNull() == name) args.drop(1) else args
        if (rest.size % 2 != 0) usageError("options come as --name value pairs")
        val options = rest.chunked(2).associate { (key, value) ->
            if (!key.startsWith(OPTION_PREFIX)) usageError("expected an option, got: $key")
            key.removePrefix(OPTION_PREFIX) to value
        }
        return CliArgs(command, options)
    }

    // rewriteBatchedStatements folds the seed's batches into multi-row inserts.
    private fun connect(env: Map<String, String>): Connection {
        fun required(key: String): String = env[key] ?: usageError("$key is not set")
        val url = required(ENV_URL)
        val properties = Properties()
        properties["user"] = required(ENV_USER)
        properties["password"] = required(ENV_PASSWORD)
        properties["rewriteBatchedStatements"] = "true"
        return DriverManager.getConnection(url, properties)
    }
}
