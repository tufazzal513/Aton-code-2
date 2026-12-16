package com.atoncode.app.core.files

/**
 * STEP 5 canonical name for the file-tool abstraction.
 *
 * The actual interface is [ProjectStorageOperations] (with [LocalDirectoryFileStore] for direct
 * paths and `SafProjectStorageBackend` for Storage-Access-Framework folder grants). This is a
 * **type alias only** — every existing call site keeps compiling unchanged, while the agent
 * layer and future code can refer to the single Step-5 name.
 */
typealias FileSystemProvider = ProjectStorageOperations
