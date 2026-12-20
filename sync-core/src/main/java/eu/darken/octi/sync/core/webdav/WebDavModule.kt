package eu.darken.octi.sync.core.webdav

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.IntoSet
import eu.darken.octi.common.sync.ConnectorType
import eu.darken.octi.sync.core.ConnectorTypeKey
import eu.darken.octi.sync.core.ConnectorUiContribution
import eu.darken.octi.sync.core.ConnectorHub

@InstallIn(SingletonComponent::class)
@Module
abstract class WebDavModule {

    @Binds
    @IntoSet
    abstract fun hub(hub: WebDavHub): ConnectorHub


    @Binds
    @IntoMap
    @ConnectorTypeKey(ConnectorType.WEBDAV)
    abstract fun uiContribution(c: WebDavUiContribution): ConnectorUiContribution
}