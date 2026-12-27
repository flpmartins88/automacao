package automation.item

import automation.events.Type
import automation.item.domain.Item
import automation.item.infrastructure.ItemProducer
import automation.item.rest.ItemRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.BodyInserters

@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class ItemControllerTest : SpringBaseTest() {

    @Test
    @Order(1)
    fun `should return bad request when name is blank`() {
        webTestClient.post().uri("/items")
            .body(BodyInserters.fromValue(ItemRequest(name = "", price = 100)))
            .exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("name")
    }

    @Test
    @Order(2)
    fun `should return bad request for malformed json`() {
        webTestClient.post().uri("/items")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""{"name":}""")
            .exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.errors").isArray
    }

    @Test
    @Order(3)
    fun shouldCreateItem() {
        val itemRequest = ItemRequest(name = "Teclado", price = 2000)

        webTestClient.post().uri("/items")
            .body(BodyInserters.fromValue(itemRequest))
            .exchange()
            .expectStatus().isCreated
            .expectBody()
            .jsonPath("$.id").exists()
            .jsonPath("$.name").isEqualTo(itemRequest.name!!)
            .jsonPath("$.price").isEqualTo(itemRequest.price!!)

        val processed = flushOutbox()
        assertEquals(1, processed)

        val record = getConsumerRecord()
        assertEquals(itemRequest.name, record.value().name)
        assertEquals(Type.NEW, record.value().type)
        assertNotNull(record.headers().lastHeader(ItemProducer.EVENT_ID_HEADER))
    }

    @Test
    @Order(4)
    fun `should get item by id`() {
        val saved = persist(Item(name = "Mouse", price = 1500))

        webTestClient.get().uri("/items/{id}", saved.id)
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.id").isEqualTo(saved.id!!)
            .jsonPath("$.name").isEqualTo(saved.name)
            .jsonPath("$.price").isEqualTo(saved.price)
    }

    @Test
    @Order(5)
    fun `should return not found when getting missing item`() {
        webTestClient.get().uri("/items/{id}", NON_EXISTENT_ITEM_ID)
            .exchange()
            .expectStatus().isNotFound
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("id")
            .jsonPath("$.errors[0].message").isEqualTo("Item '$NON_EXISTENT_ITEM_ID' not found")
    }

    @Test
    @Order(6)
    fun `should update item`() {
        val saved = persist(Item(name = "Caneta", price = 200))
        val update = ItemRequest(name = "Caneta azul", price = 250)

        webTestClient.put().uri("/items/{id}", saved.id)
            .body(BodyInserters.fromValue(update))
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.id").isEqualTo(saved.id!!)
            .jsonPath("$.name").isEqualTo(update.name!!)
            .jsonPath("$.price").isEqualTo(update.price!!)

        val processed = flushOutbox()
        assertEquals(1, processed)

        val record = getConsumerRecord()
        assertEquals(saved.id, record.value().id)
        assertEquals(update.name, record.value().name)
        assertEquals(Type.UPDATED, record.value().type)
        assertNotNull(record.headers().lastHeader(ItemProducer.EVENT_ID_HEADER))
    }

    @Test
    @Order(7)
    fun `should return not found when updating missing item`() {
        val update = ItemRequest(name = "Lápis", price = 100)

        webTestClient.put().uri("/items/{id}", NON_EXISTENT_ITEM_ID)
            .body(BodyInserters.fromValue(update))
            .exchange()
            .expectStatus().isNotFound
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("id")
    }

    @Test
    @Order(8)
    fun shouldGetAllItems() {
        itemRepository.deleteAll().block()
        persist(Item(name = "Caneta", price = 200))
        persist(Item(name = "Lápis", price = 100))

        webTestClient.get().uri("/items")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.length()").isEqualTo(2)
    }

    @Test
    @Order(9)
    fun `should delete item and publish deleted event`() {
        val saved = persist(Item(name = "Teclado", price = 5000))

        webTestClient.delete().uri("/items/{id}", saved.id)
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.id").isEqualTo(saved.id!!)
            .jsonPath("$.name").isEqualTo(saved.name)
            .jsonPath("$.price").isEqualTo(saved.price)

        val processed = flushOutbox()
        assertEquals(1, processed)

        val record = getConsumerRecord()
        assertEquals(saved.id, record.value().id)
        assertEquals(saved.name, record.value().name)
        assertEquals(Type.DELETED, record.value().type)
        assertNotNull(record.headers().lastHeader(ItemProducer.EVENT_ID_HEADER))
    }

    @Test
    @Order(10)
    fun `should return not found when item does not exist`() {
        webTestClient.delete().uri("/items/{id}", NON_EXISTENT_ITEM_ID)
            .exchange()
            .expectStatus().isNotFound
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("id")
    }

    @Test
    @Order(11)
    fun `should return not found if deleted two times`() {
        val saved = persist(Item(name = "Borracha", price = 300))

        webTestClient.delete().uri("/items/{id}", saved.id)
            .exchange()
            .expectStatus().isOk

        webTestClient.delete().uri("/items/{id}", saved.id)
            .exchange()
            .expectStatus().isNotFound
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("id")
    }
}
