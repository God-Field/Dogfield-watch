package com.watchfield.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WireCodecAndProfileTest {
    @Test
    fun `item catalog loads all en json items cleanly`() {
        val catalog = ItemCatalog.default
        assertTrue(catalog.size > 250, "Expected full God Field catalog, got ${catalog.size}")
        assertEquals("Discard", catalog.requireById(1).name)
        assertEquals(Category.TRADE, catalog.requireById(1).category)
    }

    @Test
    fun `firestore document unwrapper decodes nested room and game state`() {
        val firestoreDoc = """
        {
          "name": "projects/godfield/databases/(default)/documents/modes/private/rooms/abc",
          "fields": {
            "tiebreakGF": { "integerValue": "100" },
            "users": {
              "arrayValue": {
                "values": [
                  { "mapValue": { "fields": { "id": { "stringValue": "u1" }, "name": { "stringValue": "Alice" } } } },
                  { "mapValue": { "fields": { "id": { "stringValue": "u2" }, "name": { "stringValue": "Bob" } } } }
                ]
              }
            },
            "game": {
              "mapValue": {
                "fields": {
                  "gf": { "integerValue": "3" },
                  "attackTurnPlayerId": { "integerValue": "1" },
                  "isOver": { "booleanValue": false },
                  "updateCount": { "integerValue": "7" },
                  "players": {
                    "arrayValue": {
                      "values": [
                        {
                          "mapValue": {
                            "fields": {
                              "id": { "integerValue": "1" },
                              "userId": { "stringValue": "u1" },
                              "name": { "stringValue": "Alice" },
                              "team": { "integerValue": "0" },
                              "hp": { "integerValue": "40" },
                              "mp": { "integerValue": "10" },
                              "cp": { "integerValue": "20" },
                              "curses": { "arrayValue": { "values": [ { "stringValue": "fog" } ] } },
                              "items": {
                                "arrayValue": {
                                  "values": [
                                    { "mapValue": { "fields": { "id": { "integerValue": "1" }, "modelId": { "integerValue": "6" } } } }
                                  ]
                                }
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
          }
        }
        """.trimIndent()

        val unwrapped = WireCodec.unwrapFirestoreDocument(Json.parseToJsonElement(firestoreDoc).jsonObject)
        val room = WireCodec.decodeRoomState(unwrapped)
        assertEquals(2, room.users.size)
        assertEquals(100, room.tiebreakGF)
        val game = room.game
        assertNotNull(game)
        assertEquals(3, game!!.gf)
        assertEquals(7, game.updateCount)
        assertEquals(Curse.FOG, game.players[0].curses.single())
        assertEquals(6, game.players[0].items[0].modelId)
    }

    @Test
    fun `server adapter registry defaults to godfield net and supports custom dogfield`() {
        val registry = ServerAdapterRegistry()
        val live = registry.createTransport(ServerProfile.GODFIELD_NET)
        assertTrue(live is GodFieldNetTransport)
        assertEquals("https://godfield.net", live.profile.baseUrl)

        val custom = ServerProfile.customDogfield("http://127.0.0.1:8787/")
        val local = registry.createTransport(custom)
        assertTrue(local is DogfieldLocalTransport)
        assertEquals("http://127.0.0.1:8787", local.profile.baseUrl)
        assertEquals("http://127.0.0.1:8787/api/functions", local.profile.functionsBaseUrl)
    }
}
