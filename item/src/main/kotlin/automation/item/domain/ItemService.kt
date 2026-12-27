package automation.item.domain

import automation.events.Type
import automation.item.infrastructure.outbox.OutboxWriter
import org.springframework.stereotype.Service
import org.springframework.transaction.reactive.TransactionalOperator
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

/**
 * Service to manipulate item domain
 *
 * @author Felipe Martins
 */
@Service
class ItemService(
    private val itemRepository: ItemRepository,
    private val outboxWriter: OutboxWriter,
    private val transactionalOperator: TransactionalOperator
) {

    /**
     * Adds a new Item
     *
     * @param item Item Data
     * @return Same item
     */
    fun create(item: Item): Mono<Item> =
        transactionalOperator.transactional(
            itemRepository.save(item)
                .flatMap { outboxWriter.enqueue(it, Type.NEW).thenReturn(it) }
        )

    /**
     * Sets new values in item
     *
     * @param id Item's id
     * @param item Item Data
     *
     * @return Current state of this item
     */
    fun update(id: Long, item: Item): Mono<Item> =
        transactionalOperator.transactional(
            itemRepository.findById(id)
                .switchIfEmpty(Mono.error(ItemNotFoundException(id)))
                .setValues(item)
                .update()
                .flatMap { outboxWriter.enqueue(it, Type.UPDATED).thenReturn(it) }
        )

    /**
     * Returns all items
     *
     * @return A Flux of [Item]
     */
    fun getAll(): Flux<Item> =
        itemRepository.findAll()

    /**
     * Return a single Item
     *
     * @param id Item's id
     *
     * @return An [Item]
     */
    fun get(id: Long): Mono<Item> =
        itemRepository.findById(id)
            .switchIfEmpty(Mono.error(ItemNotFoundException(id)))

    private fun Mono<Item>.update() =
        this.flatMap { itemRepository.save(it) }

    private fun Mono<Item>.setValues(newValues: Item) =
        this.map {
            it.name = newValues.name
            it.price = newValues.price
            it
        }

    /**
     * Deletes an item
     *
     * @param id Item's id
     *
     * @return Removed item
     * @throws ItemNotFoundException if an item with this ID was not found
     */
    fun delete(id: Long): Mono<Item> =
        transactionalOperator.transactional(
            this.itemRepository.findById(id)
                .switchIfEmpty(Mono.error(ItemNotFoundException(id)))
                .flatMap { this.itemRepository.deleteById(id).thenReturn(it) }
                .flatMap { outboxWriter.enqueue(it, Type.DELETED).thenReturn(it) }
        )
}
