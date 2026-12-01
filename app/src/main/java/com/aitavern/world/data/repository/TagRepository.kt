package com.aitavern.world.data.repository

import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.TagCrossRef
import com.aitavern.world.data.entity.TagEntity
import com.aitavern.world.data.entity.TagScope
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class TagCatalog(val assignments: Map<String, List<String>> = emptyMap()) {
    fun tags(kind: String, id: String) = assignments["${TagScope.from(kind)?.name}:$id"].orEmpty()
    fun matches(kind: String, id: String, selected: String?) = selected == null || selected in tags(kind, id)
}

@Singleton
class TagRepository @Inject constructor(private val database: AppDatabase) {
    private val dao = database.tagDao()
    fun labels(scope: TagScope) = dao.observeLabels(scope.name)
    val catalog = dao.observeAssignments().map { assignments ->
        TagCatalog(assignments.groupBy({ "${it.scope}:${it.entityId}" }, { it.name }))
    }

    suspend fun create(scope: TagScope, value: String) = database.withTransaction {
        val name = name(value)
        val key = name.lowercase()
        require(dao.find(scope.name, key) == null) { "已存在这个标签" }
        dao.insert(TagEntity(UUID.randomUUID().toString(), scope.name, name, key))
    }

    suspend fun rename(scope: TagScope, previous: String, value: String) = database.withTransaction {
        val row = existing(scope, previous)
        val name = name(value)
        val key = name.lowercase()
        require(row.nameKey == key || dao.find(scope.name, key) == null) { "已存在这个标签" }
        dao.update(row.copy(name = name, nameKey = key))
    }

    suspend fun delete(scope: TagScope, name: String) = database.withTransaction {
        dao.delete(existing(scope, name))
    }

    suspend fun toggle(scope: TagScope, id: String, name: String) = database.withTransaction {
        require(id.isNotBlank())
        val tag = existing(scope, name)
        if (dao.unlink(tag.id, id) == 0) dao.link(TagCrossRef(tag.id, id))
    }

    private suspend fun existing(scope: TagScope, name: String) =
        requireNotNull(dao.find(scope.name, name.lowercase())) { "标签已不存在" }

    private fun name(value: String) = value.trim().also {
        require(it.isNotEmpty() && it.length <= 32) { "标签名称需为1至32个字" }
    }
}
