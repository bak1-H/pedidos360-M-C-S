import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth/auth.service';
import { NavigationItem } from './core/config/app-settings';

interface NavigationEntry extends NavigationItem {
  sistema?: boolean;
  labelAdmin?: string;
}

@Component({
  standalone: true,
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);

  protected readonly menuAbierto = signal(false);

  private readonly navigationItems: NavigationEntry[] = [
    { label: 'Inicio', path: '/', roles: [], exact: true },
    { label: 'Mis pedidos', labelAdmin: 'Pedidos', path: '/pedidos', roles: ['CLIENTE', 'ADMIN'] },
    { label: 'Mis entregas', path: '/envios', roles: ['REPARTIDOR'] },
    { label: 'Despacho', path: '/admin', roles: ['ADMIN'] },
    { label: 'Usuarios', path: '/usuarios', roles: ['ADMIN'] },
    { label: 'Avisos enviados', path: '/notificaciones', roles: ['ADMIN'] },
    { label: 'RabbitMQ', path: '/rabbit', roles: ['ADMIN'], sistema: true },
    { label: 'Kafka', path: '/kafka', roles: ['ADMIN'], sistema: true },
  ];

  private readonly visibleNavigation = computed(() =>
    this.navigationItems.filter((item) => this.canSee(item)),
  );

  protected readonly navegacionNegocio = computed(() =>
    this.visibleNavigation()
      .filter((item) => !item.sistema)
      .map((item) => ({
        ...item,
        label: item.labelAdmin && this.auth.hasAnyRole(['ADMIN']) ? item.labelAdmin : item.label,
      })),
  );

  protected readonly navegacionSistema = computed(() =>
    this.visibleNavigation().filter((item) => item.sistema),
  );

  protected alternarMenu(): void {
    this.menuAbierto.update((abierto) => !abierto);
  }

  protected cerrarMenu(): void {
    this.menuAbierto.set(false);
  }

  protected logout(): void {
    this.auth.logout();
  }

  private canSee(item: NavigationEntry): boolean {
    if (item.roles.length === 0) {
      return true;
    }

    return this.auth.isAuthenticated() && this.auth.hasAnyRole(item.roles);
  }
}
