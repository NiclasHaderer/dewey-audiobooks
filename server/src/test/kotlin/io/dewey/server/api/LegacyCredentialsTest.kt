package io.dewey.server.api

import io.dewey.client.models.DeweyLoginUser
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.database.tables.UserTable
import io.dewey.server.deweyServer
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

// Both fixtures were written by the server while it hashed with Spring Security's Argon2PasswordEncoder and stored its
// signing key with BouncyCastle's JcaPEMWriter, so existing installs keep their passwords and tokens.
class LegacyCredentialsTest : DeweyTest() {
    @Test
    fun `a password hashed by Spring Security still logs in`() =
        deweyServer {
            transaction {
                UserTable.update({ UserTable.username eq "admin" }) {
                    it[passwordHash] =
                        "\$argon2id\$v=19\$m=16384,t=2,p=1\$1tVBq8Qrd9wKaS6dJXr+vg\$ldtEpMfswXbPSJEnAvnn9x+oBxrR2CDR+Mot316zkoU"
                }
            }

            val right = api.loginUser(DeweyLoginUser(password = "correct horse battery staple", username = "admin"))
            assertEquals(HttpStatusCode.OK, right.status)
            val wrong = api.loginUser(DeweyLoginUser(password = "correct horse battery", username = "admin"))
            assertEquals(HttpStatusCode.BadRequest, wrong.status)
        }

    @Test
    fun `a key file written by BouncyCastle keeps its key`() {
        config.jwtKeyFile.writeText(checkNotNull(javaClass.getResource("/legacy-jwt.pem")).readText())

        deweyServer {
            val key = api
                .retrieveJwks()
                .body()
                .keys
                .single()
            assertEquals("RSA", key.kty)
            assertEquals("sig", key.use)
            assertEquals("AQAB", key.e)
            assertEquals(
                "5gmWgekE66pKNSH_-r5zYNPB1jgFFo8pIcCj6qeDrujufJOCfivJEEVT9CeBh3KXbgilIeapDospTt5Z6yQtXtQDjN9X" +
                    "2pL5qPMx029k213y_NYidiJzndacxlc4YtCr4QaXNLFAkpirRWa0Qz8VcVxbVzQnGX-yBbcrDAXKTmpg_YeZ48TstV7X" +
                    "sV3vALYLAuO6QJATuOh6agzeKPYvrhTSc7UgvRkFm2k5JZ4xUu-XeJ0_7Ow7kf7ViYiOk_Ui5rBrDGrTGAZjnOYfYqa0" +
                    "cbwF3rwUSG3bS-TIwWrPSPO99hOvaHgJd1TADHBrnabXSu6pwYp9BALZu6gE7fv9Sw",
                key.n,
            )
        }
    }
}
