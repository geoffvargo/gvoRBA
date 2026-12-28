import { Room } from './room.model';
import { User } from './user.model';

export class BookingResponse {
	id = -1;
	room = new Room();
	user = new User();
	startsAt: Date = new Date();
	endsAt: Date = new Date();
	cancelledAt: Date | null = null;
	purpose = '';
	status = '';
	attendees: User[] = [];
	
	constructor(id = -1,
	            room = new Room(),
	            user = new User(),
	            startsAt: Date = new Date(),
	            endsAt: Date = new Date(),
	            cancelledAt: Date | null = null,
	            purpose = '',
	            status = '',
	            attendees: User[] = [],) {
		this.id = id;
		this.room = room;
		this.user = user;
		this.startsAt = startsAt;
		this.endsAt = endsAt;
		this.cancelledAt = cancelledAt;
		this.purpose = purpose;
		this.status = status;
		this.attendees = attendees;
	}
}
